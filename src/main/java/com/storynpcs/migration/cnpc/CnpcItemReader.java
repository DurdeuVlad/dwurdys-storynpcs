package com.storynpcs.migration.cnpc;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import com.storynpcs.item.SavedItemData;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

/**
 * What the running game makes of CustomNPCs files. They are always from an older
 * Minecraft (1.21.1 or 1.20.1): CustomNPCs does not exist for this version.
 */
@FunctionalInterface
public interface CnpcItemReader {

    /** Empty for an empty slot. */
    Optional<CnpcItem> read(CompoundTag stack);

    /**
     * The whole stack as a bank vault keeps it: "" for a plain item, and empty when
     * this server has no such item.
     */
    default Optional<String> saved(CompoundTag stack) {
        return read(stack).map(item -> item.data().isEmpty() ? "" : stack.toString());
    }

    /** Whether the running game understands a command, written as for the server console. */
    default boolean understands(String command) {
        return true;
    }

    /** Whether the running game has a block with this name. */
    default boolean hasBlock(String name) {
        return true;
    }

    /** Component texts such as names keep characters like {@code <} and {@code '} readable. */
    Gson JSON = new GsonBuilder().disableHtmlEscaping().create();

    /** Converts with the items of the running server, and tries commands with its command list. */
    static CnpcItemReader of(MinecraftServer server) {
        CnpcItemReader items = of(server.registryAccess());
        return new CnpcItemReader() {
            @Override
            public Optional<CnpcItem> read(CompoundTag stack) {
                return items.read(stack);
            }

            @Override
            public Optional<String> saved(CompoundTag stack) {
                CompoundTag one = stack.copy();
                if (one.get("Count") instanceof net.minecraft.nbt.NumericTag) one.putByte("Count", (byte) 1);
                else one.putInt("count", 1);
                return SavedItemData.readStack(server.registryAccess(), one).filter(item -> !item.isEmpty())
                        .map(item -> item.getComponentsPatch().isEmpty() ? ""
                                : SavedItemData.write(server.registryAccess(), item).toString());
            }

            @Override
            public boolean hasBlock(String name) {
                Identifier id = Identifier.tryParse(name);
                return id != null && BuiltInRegistries.BLOCK.containsKey(id);
            }

            @Override
            public boolean understands(String command) {
                // Only parsed, never run.
                return Commands.getParseException(server.getCommands().getDispatcher().parse(
                        command.replace("%player%", "Player"), server.createCommandSourceStack())) == null;
            }
        };
    }

    /** Converts with these items, and takes every command as good. */
    static CnpcItemReader of(HolderLookup.Provider registries) {
        return saved -> {
            Optional<CnpcItem> raw = unchecked().read(saved);
            if (raw.isEmpty()) return raw;
            CompoundTag one = saved.copy();
            // Shops and drops may hold more than a stack, which the game's own reader refuses.
            if (CnpcNbt.hasNumber(one, "Count")) one.putByte("Count", (byte) 1);
            else one.putInt("count", 1);
            ItemStack stack = SavedItemData.readStack(registries, one).orElse(ItemStack.EMPTY);
            if (stack.isEmpty()) {
                return Optional.of(new CnpcItem(raw.get().id(), raw.get().count(), raw.get().data(), false));
            }
            String data = "";
            if (!stack.getComponentsPatch().isEmpty()) {
                JsonElement json = DataComponentPatch.CODEC.encodeStart(
                        registries.createSerializationContext(JsonOps.INSTANCE),
                        stack.getComponentsPatch()).getOrThrow();
                // JSON has only one kind of number. As text, custom data keeps {token:500} and {kind:1b}
                // apart, and a datapack still knows the item that a shop or quest hands out.
                CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
                if (custom != null) {
                    json.getAsJsonObject().addProperty("minecraft:custom_data", custom.copyTag().toString());
                }
                data = JSON.toJson(json);
            }
            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            return Optional.of(new CnpcItem(id, raw.get().count(), data, true));
        };
    }

    /** Takes over what the file says, without looking the item up. */
    static CnpcItemReader unchecked() {
        return saved -> {
            String id = saved.getStringOr("id", "").trim();
            int count = CnpcNbt.hasNumber(saved, "Count") ? saved.getIntOr("Count", 0)
                    : CnpcNbt.hasNumber(saved, "count") ? saved.getIntOr("count", 0) : 1;
            if (id.isEmpty() || id.equals("minecraft:air") || count < 1) return Optional.empty();
            if (id.indexOf(':') < 0) id = "minecraft:" + id;
            String data = "";
            if (!saved.getCompoundOrEmpty("components").isEmpty()) {
                data = JSON.toJson(NbtOps.INSTANCE.convertTo(JsonOps.INSTANCE, saved.getCompoundOrEmpty("components")));
            } else if (!saved.getCompoundOrEmpty("tag").isEmpty()) {
                data = saved.getCompoundOrEmpty("tag").toString();
            }
            return Optional.of(new CnpcItem(id, count, data, true));
        };
    }
}
