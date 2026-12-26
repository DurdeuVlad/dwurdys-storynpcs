package com.storynpcs.migration.cnpc;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.serialization.JsonOps;
import com.storynpcs.compat.ItemData;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

/** What the running game makes of CustomNPCs files, which are from this Minecraft version or from 1.21.1. */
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

    /** Looks the items up in the running server and turns the data of 1.21.1 into the tag of 1.20.1. */
    static CnpcItemReader ofServer(MinecraftServer server) {
        return new CnpcItemReader() {
            @Override
            public Optional<CnpcItem> read(CompoundTag stack) {
                return unchecked().read(stack).map(raw -> one(raw, stack)
                        .map(item -> new CnpcItem(BuiltInRegistries.ITEM.getKey(item.getItem()).toString(),
                                raw.count(), ItemData.writeSpecial(item), true))
                        .orElseGet(() -> new CnpcItem(raw.id(), raw.count(), raw.data(), false)));
            }

            @Override
            public Optional<String> saved(CompoundTag stack) {
                return unchecked().read(stack).flatMap(raw -> one(raw, stack))
                        .map(item -> ItemData.writeSpecial(item).isEmpty() ? ""
                                : item.save(new CompoundTag()).toString());
            }

            @Override
            public boolean hasBlock(String name) {
                ResourceLocation id = ResourceLocation.tryParse(name);
                return id != null && BuiltInRegistries.BLOCK.containsKey(id);
            }

            @Override
            public boolean understands(String command) {
                // Only parsed, never run.
                return Commands.getParseException(server.getCommands().getDispatcher().parse(
                        command.replace("%player%", "Player"), server.createCommandSourceStack())) == null;
            }

            /** One of the item, or empty when this server does not have it. */
            private Optional<ItemStack> one(CnpcItem raw, CompoundTag stack) {
                ResourceLocation id = ResourceLocation.tryParse(raw.id());
                // Not the JSON of the file: that has only one kind of number and would turn {kind:1b} into {kind:1}.
                CompoundTag components = stack.getCompound("components");
                String said = components.isEmpty() ? raw.data() : components.toString();
                return Optional.ofNullable(id).flatMap(BuiltInRegistries.ITEM::getOptional)
                        .map(item -> ItemData.stack(item, 1, said));
            }
        };
    }

    /** Takes over what the file says, without looking the item up. */
    static CnpcItemReader unchecked() {
        return saved -> {
            String id = saved.getString("id").trim();
            int count = saved.contains("Count", Tag.TAG_ANY_NUMERIC) ? saved.getInt("Count")
                    : saved.contains("count", Tag.TAG_ANY_NUMERIC) ? saved.getInt("count") : 1;
            if (id.isEmpty() || id.equals("minecraft:air") || count < 1) return Optional.empty();
            if (id.indexOf(':') < 0) id = "minecraft:" + id;
            String data = "";
            if (!saved.getCompound("components").isEmpty()) {
                data = JSON.toJson(NbtOps.INSTANCE.convertTo(JsonOps.INSTANCE, saved.getCompound("components")));
            } else if (!saved.getCompound("tag").isEmpty()) {
                data = saved.getCompound("tag").toString();
            }
            return Optional.of(new CnpcItem(id, count, data, true));
        };
    }
}
