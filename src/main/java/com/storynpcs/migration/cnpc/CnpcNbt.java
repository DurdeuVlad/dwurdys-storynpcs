package com.storynpcs.migration.cnpc;

import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiFunction;

/** The list shapes that CustomNPCs uses for maps and inventories. */
final class CnpcNbt {

    private CnpcNbt() {}

    static boolean hasNumber(CompoundTag tag, String key) {
        return tag.get(key) instanceof NumericTag;
    }

    static int number(CompoundTag tag, String key, int absent) {
        return hasNumber(tag, key) ? tag.getIntOr(key, 0) : absent;
    }

    /** {@code [{Slot: 0, <value>: ...}]} */
    static <T> Map<Integer, T> bySlot(ListTag list, BiFunction<CompoundTag, String, T> read, String valueKey) {
        Map<Integer, T> map = new TreeMap<>();
        for (CompoundTag entry : compounds(list)) map.put(entry.getIntOr("Slot", 0), read.apply(entry, valueKey));
        return map;
    }

    static Map<Integer, Integer> ints(CompoundTag tag, String key) {
        return bySlot(tag.getListOrEmpty(key), (entry, k) -> entry.getIntOr(k, 0), "Integer");
    }

    static Map<Integer, String> texts(CompoundTag tag, String key) {
        return bySlot(tag.getListOrEmpty(key), (entry, k) -> entry.getStringOr(k, ""), "Value");
    }

    static List<CompoundTag> compounds(ListTag list) {
        List<CompoundTag> out = new ArrayList<>();
        for (Tag entry : list) {
            if (entry instanceof CompoundTag compound) out.add(compound);
        }
        return out;
    }

    static List<CompoundTag> compounds(CompoundTag tag, String key) {
        return compounds(tag.getListOrEmpty(key));
    }

    /** What scripts have saved, as scripts here can read it: text, numbers and true or false. */
    static CompoundTag scriptData(CompoundTag saved) {
        CompoundTag data = new CompoundTag();
        for (String key : saved.keySet()) {
            Tag value = saved.get(key);
            if (value instanceof ByteTag) data.put(key, value);
            else if (value instanceof NumericTag number) data.putDouble(key, number.doubleValue());
            else if (value instanceof StringTag) data.put(key, value);
        }
        return data;
    }

    /** An item list saved directly, or inside an inventory ({@code NpcMiscInv}); empty slots are left out. */
    static Map<Integer, CnpcItem> items(CompoundTag tag, String key, CnpcItemReader reader) {
        ListTag list = tag.get(key) instanceof CompoundTag
                ? tag.getCompoundOrEmpty(key).getListOrEmpty("NpcMiscInv")
                : tag.getListOrEmpty(key);
        Map<Integer, CnpcItem> items = new TreeMap<>();
        for (CompoundTag entry : compounds(list)) {
            CompoundTag stack = entry.copy();
            stack.remove("Slot");
            reader.read(stack).ifPresent(item -> items.put(entry.getByteOr("Slot", (byte) 0) & 0xFF, item));
        }
        return items;
    }

    /** {@code {Lines: [{Line, Song, Slot}]}} */
    static List<CompoundTag> lines(CompoundTag tag, String key) {
        return compounds(tag.getCompoundOrEmpty(key), "Lines");
    }
}
