package com.storynpcs.runtime.quest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Where NPCs and quest location blocks were seen last. An NPC in a chunk that is not loaded
 * exists only on disk, so without this nobody could be led to it. Saved with the world.
 */
public final class RememberedPlaces extends SavedData {

    private static final String FILE = "storynpcs_places";

    /** An NPC, by its definition. */
    public record NpcPlace(String npcId, String dimension, BlockPos pos, BlockPos home) {
        public NpcPlace(String npcId, String dimension, BlockPos pos) { this(npcId, dimension, pos, pos); }
    }

    /** Where a quest location block stands. */
    public record BlockPlace(String dimension, BlockPos pos) {}

    /** What a quest location block says about itself. */
    public record Location(String name, int range) {}

    private final Map<UUID, NpcPlace> npcs = new HashMap<>();
    private final Map<BlockPlace, Location> locations = new HashMap<>();

    private RememberedPlaces() {}

    public static RememberedPlaces of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(RememberedPlaces::new, RememberedPlaces::load), FILE);
    }

    public Map<UUID, NpcPlace> npcs() { return npcs; }

    public Map<BlockPlace, Location> locations() { return locations; }

    public void remember(UUID npc, NpcPlace place) {
        if (!place.equals(npcs.put(npc, place))) setDirty();
    }

    public void forget(UUID npc) {
        if (npcs.remove(npc) != null) setDirty();
    }

    public void remember(BlockPlace place, Location location) {
        if (location.name().isBlank()) {
            forget(place);
        } else if (!location.equals(locations.put(place, location))) {
            setDirty();
        }
    }

    public void forget(BlockPlace place) {
        if (locations.remove(place) != null) setDirty();
    }

    // ---- saving ----

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag npcList = new ListTag();
        npcs.forEach((uuid, place) -> {
            CompoundTag entry = position(place.dimension(), place.pos());
            entry.putUUID("Uuid", uuid);
            entry.putString("Npc", place.npcId());
            entry.putLong("Home", place.home().asLong());
            npcList.add(entry);
        });
        tag.put("Npcs", npcList);
        ListTag locationList = new ListTag();
        locations.forEach((place, location) -> {
            CompoundTag entry = position(place.dimension(), place.pos());
            entry.putString("Name", location.name());
            entry.putInt("Range", location.range());
            locationList.add(entry);
        });
        tag.put("Locations", locationList);
        return tag;
    }

    private static CompoundTag position(String dimension, BlockPos pos) {
        CompoundTag entry = new CompoundTag();
        entry.putString("Dimension", dimension);
        entry.putLong("Pos", pos.asLong());
        return entry;
    }

    static RememberedPlaces load(CompoundTag tag, HolderLookup.Provider registries) {
        RememberedPlaces places = new RememberedPlaces();
        for (Tag one : tag.getList("Npcs", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) one;
            if (!entry.hasUUID("Uuid")) continue;
            long pos = entry.getLong("Pos");
            places.npcs.put(entry.getUUID("Uuid"), new NpcPlace(entry.getString("Npc"), entry.getString("Dimension"),
                    BlockPos.of(pos), BlockPos.of(entry.contains("Home") ? entry.getLong("Home") : pos)));
        }
        for (Tag one : tag.getList("Locations", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) one;
            places.locations.put(new BlockPlace(entry.getString("Dimension"), BlockPos.of(entry.getLong("Pos"))),
                    new Location(entry.getString("Name"), entry.getInt("Range")));
        }
        return places;
    }
}
