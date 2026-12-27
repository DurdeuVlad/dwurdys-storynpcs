package com.storynpcs.runtime.ranking;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** What everybody had when the running day, week or month began. Saved with the world. */
final class PeriodStarts extends SavedData {

    private static final String FILE = "storynpcs_rankings";

    /**
     * @param number which day, week or month it is
     * @param asked  the day on which somebody last looked at it
     */
    record Start(long number, long asked, Map<String, Long> values) {}

    /** What is counted since when -> the values at the start; whoever is missing had nothing. */
    private final Map<String, Start> starts = new HashMap<>();

    static PeriodStarts of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(PeriodStarts::new, PeriodStarts::load), FILE);
    }

    Set<String> keys() { return Set.copyOf(starts.keySet()); }

    Start get(String key) { return starts.get(key); }

    void put(String key, Start start) {
        starts.put(key, start);
        setDirty();
    }

    void forget(String key) {
        if (starts.remove(key) != null) setDirty();
    }

    // ---- saving ----

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        starts.forEach((key, start) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("Key", key);
            entry.putLong("Number", start.number());
            entry.putLong("Asked", start.asked());
            CompoundTag values = new CompoundTag();
            start.values().forEach(values::putLong);
            entry.put("Values", values);
            list.add(entry);
        });
        tag.put("Starts", list);
        return tag;
    }

    private static PeriodStarts load(CompoundTag tag, HolderLookup.Provider registries) {
        PeriodStarts loaded = new PeriodStarts();
        for (Tag one : tag.getList("Starts", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) one;
            CompoundTag saved = entry.getCompound("Values");
            Map<String, Long> values = new HashMap<>();
            for (String who : saved.getAllKeys()) values.put(who, saved.getLong(who));
            loaded.starts.put(entry.getString("Key"), new Start(entry.getLong("Number"),
                    entry.getLong("Asked"), values));
        }
        return loaded;
    }
}
