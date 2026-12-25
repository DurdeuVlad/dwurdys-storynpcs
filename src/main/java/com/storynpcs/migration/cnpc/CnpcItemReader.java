package com.storynpcs.migration.cnpc;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import com.storynpcs.item.SavedItemData;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

/** Reads the item stacks in CustomNPCs files, of this Minecraft version and of 1.20.1. */
@FunctionalInterface
public interface CnpcItemReader {

    /** Empty for an empty slot. */
    Optional<CnpcItem> read(CompoundTag stack);

    /** Component texts such as names keep characters like {@code <} and {@code '} readable. */
    Gson JSON = new GsonBuilder().disableHtmlEscaping().create();

    /** Converts with the items of the running server. */
    static CnpcItemReader of(HolderLookup.Provider registries) {
        return saved -> {
            Optional<CnpcItem> raw = unchecked().read(saved);
            if (raw.isEmpty()) return raw;
            CompoundTag one = saved.copy();
            // Shops and drops may hold more than a stack, which the game's own reader refuses.
            if (one.contains("Count", Tag.TAG_ANY_NUMERIC)) one.putByte("Count", (byte) 1);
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
                data = JSON.toJson(json);
            }
            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            return Optional.of(new CnpcItem(id, raw.get().count(), data, true));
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
