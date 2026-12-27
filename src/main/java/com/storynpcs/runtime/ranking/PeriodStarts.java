package com.storynpcs.runtime.ranking;

import com.storynpcs.runtime.WorldTags;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** What everybody had when the running day, week or month began. Saved with the world. */
final class PeriodStarts extends SavedData {

    private static final SavedDataType<PeriodStarts> TYPE =
            WorldTags.type("rankings", PeriodStarts::load, PeriodStarts::save);

    /**
     * @param number which day, week or month it is
     * @param asked  the day on which somebody last looked at it
     */
    record Start(long number, long asked, Map<String, Long> values) {}

    /** What is counted since when -> the values at the start; whoever is missing had nothing. */
    private final Map<String, Start> starts = new HashMap<>();

    static PeriodStarts of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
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

    private CompoundTag save() {
        CompoundTag tag = new CompoundTag();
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

    private static PeriodStarts load(CompoundTag tag) {
        PeriodStarts loaded = new PeriodStarts();
        for (Tag one : tag.getListOrEmpty("Starts")) {
            CompoundTag entry = (CompoundTag) one;
            CompoundTag saved = entry.getCompoundOrEmpty("Values");
            Map<String, Long> values = new HashMap<>();
            for (String who : saved.keySet()) values.put(who, saved.getLongOr(who, 0L));
            loaded.starts.put(entry.getStringOr("Key", ""), new Start(entry.getLongOr("Number", 0L),
                    entry.getLongOr("Asked", 0L), values));
        }
        return loaded;
    }
}
