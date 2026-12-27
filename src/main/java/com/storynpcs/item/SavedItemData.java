package com.storynpcs.item;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Reads and writes the items StoryNPCs keeps in its own files: bank vaults and
 * the equipment and drops of NPCs. Minecraft converts its own files when a
 * world moves to a newer version, but not those of mods, and it reads an old
 * stack as a plain item without an error. So old items go through the same
 * conversion here as the player's inventory does.
 *
 * <p>Stacks written here name the version that wrote them. StoryNPCs for
 * Minecraft 1.21.1 and 1.20.1 did not do that: a stack of 1.20.1 is known by its
 * {@code Count}, every other stack without a version is from 1.21.1.
 */
public final class SavedItemData {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final int DATA_VERSION_1_20_1 = 3465;
    private static final int DATA_VERSION_1_21_1 = 3955;

    /** Components that hold chat text. Up to 1.21.4 that text was JSON inside a string. */
    private static final Set<String> TEXT_COMPONENTS = Set.of("custom_name", "item_name", "lore", "pages");

    /** What an anvil writes comes before what a datapack calls the item. */
    private static final List<String> NAMES = List.of("minecraft:custom_name", "custom_name",
            "minecraft:item_name", "item_name");

    private SavedItemData() {}

    /** The stack as NBT, with the Minecraft version that wrote it. */
    public static CompoundTag write(HolderLookup.Provider registries, ItemStack stack) {
        CompoundTag saved = (CompoundTag) ItemStack.CODEC.encodeStart(
                registries.createSerializationContext(NbtOps.INSTANCE), stack).getOrThrow();
        return NbtUtils.addCurrentDataVersion(saved);
    }

    /** A stack written by StoryNPCs on this or an older Minecraft version; empty when it does not exist here. */
    public static Optional<ItemStack> readStack(HolderLookup.Provider registries, CompoundTag saved) {
        return ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), currentFormat(saved))
                .resultOrPartial(error -> LOGGER.error("Could not read a saved item: {}", error));
    }

    /**
     * Puts the data of an NPC's item (name, enchantments, dye) on {@code stack}.
     * The text holds data components as JSON in the format of this Minecraft
     * version or of 1.21.1, or the item tag of Minecraft 1.20.1.
     *
     * @throws RuntimeException when the text is none of them; the stack is then unchanged
     */
    public static void apply(HolderLookup.Provider registries, ItemStack stack, String text) {
        DataComponentPatch patch;
        try {
            JsonElement components = JsonParser.parseString(text);
            patch = holdsQuotedText(components, false)
                    ? from1211(registries, stack, components).orElseGet(() -> parse(registries, components))
                    : parseCurrentOr1211(registries, stack, components);
        } catch (RuntimeException notComponents) {
            patch = fromOldTag(registries, stack, text).orElseThrow(() -> notComponents);
        }
        stack.applyComponents(patch);
    }

    /** A stack of {@code item} with this data; blank data makes a plain one. */
    public static ItemStack stack(HolderLookup.Provider registries, Item item, int count, String data) {
        ItemStack stack = new ItemStack(item, count);
        if (data != null && !data.isBlank()) {
            apply(registries, stack, data);
        }
        return stack;
    }

    /** The name that the data gives an item, for a line of text; empty when it keeps its own. */
    public static Optional<Component> name(String data) {
        if (data == null || data.isBlank()) {
            return Optional.empty();
        }
        try {
            JsonElement name = looksLikeOldTag(data)
                    ? new JsonPrimitive(TagParser.parseCompoundFully(data).getCompoundOrEmpty("display").getStringOr("Name", ""))
                    : NAMES.stream().map(JsonParser.parseString(data).getAsJsonObject()::get).filter(Objects::nonNull)
                            .findFirst().orElse(JsonNull.INSTANCE);
            if (holdsQuotedText(name, true)) name = JsonParser.parseString(name.getAsString());
            return ComponentSerialization.CODEC.parse(JsonOps.INSTANCE, name).result()
                    .filter(text -> !text.getString().isBlank());
        } catch (CommandSyntaxException | RuntimeException unreadable) {
            return Optional.empty();
        }
    }

    /** Whether {@code stack} is the item, with exactly this data unless it is blank. */
    public static boolean matches(HolderLookup.Provider registries, ItemStack stack, Item item, String data) {
        if (stack.isEmpty() || stack.getItem() != item) {
            return false;
        }
        if (data == null || data.isBlank()) {
            return true;
        }
        ItemStack wanted = stack(registries, item, 1, data);
        if (ItemStack.isSameItemSameComponents(stack, wanted)) {
            return true;
        }
        Optional<ItemStack> held = asText(registries, stack);
        Optional<ItemStack> asked = asText(registries, wanted);
        return held.isPresent() && asked.isPresent() && ItemStack.isSameItemSameComponents(held.get(), asked.get());
    }

    /**
     * The stack as it comes back from the text of a definition. JSON has only one kind of
     * number, so custom data of other mods and datapacks ({@code token: 500}) returns with
     * the smallest number type that fits and would no longer equal the original. Empty when
     * the stack holds something that cannot be written as text.
     */
    private static Optional<ItemStack> asText(HolderLookup.Provider registries, ItemStack stack) {
        var json = registries.createSerializationContext(JsonOps.INSTANCE);
        return DataComponentPatch.CODEC.encodeStart(json, stack.getComponentsPatch())
                .flatMap(components -> DataComponentPatch.CODEC.parse(json, components))
                .result().map(patch -> {
                    ItemStack copy = new ItemStack(stack.getItem());
                    copy.applyComponents(patch);
                    return copy;
                });
    }

    /** The item with this id, also when Minecraft renamed it after 1.20.1. */
    public static Optional<Item> item(Identifier id) {
        Optional<Item> item = BuiltInRegistries.ITEM.getOptional(id);
        if (item.isPresent()) {
            return item;
        }
        Tag renamed = update(References.ITEM_NAME, StringTag.valueOf(id.toString()), DATA_VERSION_1_20_1);
        return renamed.asString().map(Identifier::tryParse).flatMap(BuiltInRegistries.ITEM::getOptional);
    }

    /** The present name of a block, also when Minecraft renamed it after 1.20.1. */
    public static String blockName(String name) {
        Tag renamed = update(References.BLOCK_NAME, StringTag.valueOf(name), DATA_VERSION_1_20_1);
        return renamed.asString().orElse(name);
    }

    /** The data of a mob as an author wrote it, for example on Minecraft 1.21.1: a saddle has moved since then. */
    public static CompoundTag mobData(String mobId, CompoundTag data) {
        CompoundTag mob = data.copy();
        mob.putString("id", mobId);
        CompoundTag current = (CompoundTag) update(References.ENTITY, mob, DATA_VERSION_1_21_1);
        current.remove("id");
        return current;
    }

    /** A mob, picture or armor stand from a file of this or an older Minecraft version. */
    public static CompoundTag entity(CompoundTag saved, int version) {
        return version >= currentVersion() ? saved : (CompoundTag) update(References.ENTITY, saved.copy(), version);
    }

    /** What a chest, sign or other block of the game holds, from a file of this or an older Minecraft version. */
    public static CompoundTag blockContents(String id, CompoundTag saved, int version) {
        if (version >= currentVersion() || saved.isEmpty() || !id.startsWith("minecraft:")) {
            return saved;
        }
        CompoundTag old = saved.copy();
        old.putString("id", id);
        CompoundTag current = (CompoundTag) update(References.BLOCK_ENTITY, old, version);
        if (!saved.contains("id")) {
            current.remove("id");
        }
        return current;
    }

    /** A block with its properties, as {@link NbtUtils#writeBlockState} wrote it on this or an older version. */
    public static CompoundTag blockState(CompoundTag saved, int version) {
        return version >= currentVersion() ? saved
                : (CompoundTag) update(References.BLOCK_STATE, saved.copy(), version);
    }

    /**
     * The version that wrote a file. StoryNPCs for 1.21.1 and 1.20.1 did not name it in every file:
     * one from 1.20.1 shows it by the items and mobs in it, every other one is from 1.21.1.
     */
    public static int versionOf(CompoundTag file) {
        return NbtUtils.getDataVersion(file, looksLike1201(file) ? DATA_VERSION_1_20_1 : DATA_VERSION_1_21_1);
    }

    /** The same for the names of blocks, which do not show it. A name of 1.21.1 comes through both conversions. */
    public static int versionOfBlocks(CompoundTag file) {
        return NbtUtils.getDataVersion(file, DATA_VERSION_1_20_1);
    }

    private static boolean looksLike1201(CompoundTag file) {
        return contains(file, tag -> tag.contains("Count") && tag.contains("id") || tag.contains("Attributes"))
                && !contains(file, tag -> tag.contains("count") && tag.contains("id") || tag.contains("attributes"));
    }

    private static boolean contains(Tag data, Predicate<CompoundTag> wanted) {
        return switch (data) {
            case ListTag list -> list.stream().anyMatch(one -> contains(one, wanted));
            case CompoundTag tag -> wanted.test(tag) || tag.values().stream().anyMatch(one -> contains(one, wanted));
            default -> false;
        };
    }

    static CompoundTag currentFormat(CompoundTag saved) {
        // Minecraft 1.20.5 turned "Count" into "count" and "tag" into "components".
        boolean from1201 = saved.get("Count") instanceof net.minecraft.nbt.NumericTag && !saved.contains("count");
        int version = NbtUtils.getDataVersion(saved, from1201 ? DATA_VERSION_1_20_1 : DATA_VERSION_1_21_1);
        return version >= currentVersion() ? saved
                : (CompoundTag) update(References.ITEM_STACK, saved.copy(), version);
    }

    private static DataComponentPatch parse(HolderLookup.Provider registries, JsonElement components) {
        return DataComponentPatch.CODEC.parse(
                registries.createSerializationContext(JsonOps.INSTANCE), components).getOrThrow();
    }

    private static DataComponentPatch parseCurrentOr1211(HolderLookup.Provider registries, ItemStack stack,
                                                         JsonElement components) {
        try {
            return parse(registries, components);
        } catch (RuntimeException notCurrent) {
            return from1211(registries, stack, components).orElseThrow(() -> notCurrent);
        }
    }

    /** Components of Minecraft 1.21.1, converted; empty when they are no valid 1.21.1 components either. */
    private static Optional<DataComponentPatch> from1211(HolderLookup.Provider registries, ItemStack stack,
                                                         JsonElement components) {
        if (!components.isJsonObject()) {
            return Optional.empty();
        }
        CompoundTag old = new CompoundTag();
        old.putString("id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        old.putInt("count", 1);
        old.put("components", JsonOps.INSTANCE.convertTo(NbtOps.INSTANCE, components));
        return ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), currentFormat(old))
                .result().map(ItemStack::getComponentsPatch);
    }

    /**
     * Whether chat text is written as JSON inside a string, as up to 1.21.4. This
     * version would read it without an error and show the quotes and brackets.
     */
    static boolean holdsQuotedText(JsonElement value, boolean isText) {
        if (value instanceof JsonObject object) {
            return object.entrySet().stream().anyMatch(e -> holdsQuotedText(e.getValue(),
                    TEXT_COMPONENTS.contains(e.getKey().replaceFirst("^minecraft:", ""))
                            || isText && e.getKey().equals("raw")));
        }
        if (value instanceof JsonArray array) {
            return array.asList().stream().anyMatch(e -> holdsQuotedText(e, isText));
        }
        return isText && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                && isJsonText(value.getAsString().strip());
    }

    private static boolean isJsonText(String text) {
        if (!text.startsWith("{") && !text.startsWith("[") && !text.startsWith("\"")) {
            return false;
        }
        try {
            JsonParser.parseString(text);
            return true;
        } catch (RuntimeException plainText) {
            return false;
        }
    }

    private static Optional<DataComponentPatch> fromOldTag(HolderLookup.Provider registries, ItemStack stack, String text) {
        if (!looksLikeOldTag(text)) {
            return Optional.empty();
        }
        CompoundTag old = new CompoundTag();
        try {
            old.put("tag", TagParser.parseCompoundFully(text));
        } catch (CommandSyntaxException malformed) {
            return Optional.empty();
        }
        old.putString("id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        old.putByte("Count", (byte) 1);
        return readStack(registries, old).map(ItemStack::getComponentsPatch);
    }

    /**
     * Minecraft writes tag names without quotes, while components are written as
     * JSON with quotes. This keeps a mistake in components a reported mistake:
     * the conversion accepts any name and would hide it in the item's custom data.
     */
    static boolean looksLikeOldTag(String text) {
        return text.matches("(?s)\\s*\\{\\s*[A-Za-z0-9._+-]+\\s*:.*");
    }

    private static int currentVersion() {
        return SharedConstants.getCurrentVersion().dataVersion().version();
    }

    private static Tag update(com.mojang.datafixers.DSL.TypeReference type, Tag old, int fromVersion) {
        return DataFixers.getDataFixer().update(type, new Dynamic<>(NbtOps.INSTANCE, old),
                fromVersion, currentVersion()).getValue();
    }
}
