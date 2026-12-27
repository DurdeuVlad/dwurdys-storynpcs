package com.storynpcs.item;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Reads the items StoryNPCs keeps in its own files: bank vaults and the
 * equipment and drops of NPCs. A world or NPC file from StoryNPCs for Minecraft
 * 1.20.1 holds them in the format of that version. Minecraft converts its own
 * files when a world moves to a newer version, but not those of mods, and it
 * reads an old stack as a plain item without an error. So old items go through
 * the same conversion here as the player's inventory does.
 */
public final class SavedItemData {

    private static final int DATA_VERSION_1_20_1 = 3465;
    /** What an anvil writes comes before what a datapack calls the item. */
    private static final List<String> NAMES = List.of("minecraft:custom_name", "custom_name",
            "minecraft:item_name", "item_name");

    private SavedItemData() {}

    /** A stack written by {@link ItemStack#save}; empty when it does not exist here. */
    public static Optional<ItemStack> readStack(HolderLookup.Provider registries, CompoundTag saved) {
        return ItemStack.parse(registries, currentFormat(saved));
    }

    /**
     * Puts the data of an NPC's item (name, enchantments, dye) on {@code stack}.
     * The text holds data components as JSON, or the item tag of Minecraft 1.20.1.
     *
     * @throws RuntimeException when the text is neither; the stack is then unchanged
     */
    public static void apply(HolderLookup.Provider registries, ItemStack stack, String text) {
        DataComponentPatch patch;
        try {
            patch = DataComponentPatch.CODEC.parse(
                    registries.createSerializationContext(JsonOps.INSTANCE),
                    JsonParser.parseString(text)).getOrThrow();
        } catch (RuntimeException notComponents) {
            patch = oldData(registries, stack, text).orElseThrow(() -> notComponents);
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
            String name = looksLikeOldTag(data)
                    ? TagParser.parseTag(data).getCompound("display").getString("Name")
                    : NAMES.stream().map(JsonParser.parseString(data).getAsJsonObject()::get).filter(Objects::nonNull)
                            .map(JsonElement::getAsString).findFirst().orElse("");
            return name.isBlank() ? Optional.empty()
                    : Optional.ofNullable(Component.Serializer.fromJson(name, RegistryAccess.EMPTY));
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
    public static Optional<Item> item(ResourceLocation id) {
        Optional<Item> item = BuiltInRegistries.ITEM.getOptional(id);
        if (item.isPresent()) {
            return item;
        }
        Tag renamed = update(References.ITEM_NAME, StringTag.valueOf(id.toString()));
        return Optional.ofNullable(ResourceLocation.tryParse(renamed.getAsString()))
                .flatMap(BuiltInRegistries.ITEM::getOptional);
    }

    /** Minecraft 1.20.5 turned "Count" into "count" and "tag" into "components". */
    static CompoundTag currentFormat(CompoundTag saved) {
        if (!saved.contains("Count", Tag.TAG_ANY_NUMERIC) || saved.contains("count")) {
            return saved;
        }
        return (CompoundTag) update(References.ITEM_STACK, saved.copy());
    }

    private static Optional<DataComponentPatch> oldData(HolderLookup.Provider registries, ItemStack stack, String text) {
        if (!looksLikeOldTag(text)) {
            return Optional.empty();
        }
        CompoundTag old = new CompoundTag();
        try {
            old.put("tag", TagParser.parseTag(text));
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

    private static Tag update(com.mojang.datafixers.DSL.TypeReference type, Tag old) {
        return DataFixers.getDataFixer().update(type, new Dynamic<>(NbtOps.INSTANCE, old),
                DATA_VERSION_1_20_1, SharedConstants.getCurrentVersion().getDataVersion().getVersion()).getValue();
    }
}
