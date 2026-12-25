package com.storynpcs.migration.cnpc;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.serialization.JsonOps;
import com.storynpcs.compat.ItemData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

import java.util.Optional;

/** Reads the item stacks in CustomNPCs files, of this Minecraft version and of 1.20.1. */
@FunctionalInterface
public interface CnpcItemReader {

    /** Empty for an empty slot. */
    Optional<CnpcItem> read(CompoundTag stack);

    /** Component texts such as names keep characters like {@code <} and {@code '} readable. */
    Gson JSON = new GsonBuilder().disableHtmlEscaping().create();

    /** Looks the items up in the running server and turns the data of 1.21.1 into the tag of 1.20.1. */
    static CnpcItemReader ofServer() {
        return saved -> unchecked().read(saved).map(raw -> {
            ResourceLocation id = ResourceLocation.tryParse(raw.id());
            Item item = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
            if (item == null) return new CnpcItem(raw.id(), raw.count(), raw.data(), false);
            // Not the JSON of the file: that has only one kind of number and would turn {kind:1b} into {kind:1}.
            CompoundTag components = saved.getCompound("components");
            String said = components.isEmpty() ? raw.data() : components.toString();
            String data = ItemData.writeSpecial(ItemData.stack(item, 1, said));
            return new CnpcItem(id.toString(), raw.count(), data, true);
        });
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
