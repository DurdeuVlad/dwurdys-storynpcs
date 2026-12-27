package com.storynpcs.domain.region;

import com.storynpcs.domain.level.LevelRange;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Finds the regions at a place, the one that decides first. Made anew when a region changes.
 * Remembers which regions reach into a chunk, because monsters ask for thousands of places a second.
 */
public final class RegionIndex {

    private static final int MAX_CHUNKS = 4096;

    private final Map<String, List<Region>> byDimension = new HashMap<>();
    private final Map<String, Map<Long, List<Region>>> chunks = new HashMap<>();

    public RegionIndex(Collection<Region> regions) {
        regions.stream().filter(Region::isEnabled)
                .sorted(Comparator.comparingInt(Region::getPriority).reversed()
                        .thenComparingDouble(Region::getVolume).thenComparing(region -> region.getId().toString()))
                .forEach(region -> byDimension
                        .computeIfAbsent(region.getDimension().toString(), any -> new java.util.ArrayList<>()).add(region));
    }

    public boolean isEmpty() { return byDimension.isEmpty(); }

    public List<Region> at(String dimension, int x, int y, int z) {
        List<Region> all = byDimension.get(dimension);
        if (all == null) return List.of();
        List<Region> near = nearChunk(dimension, all, x >> 4, z >> 4);
        return near.isEmpty() ? near : near.stream().filter(region -> region.contains(x, y, z)).toList();
    }

    private List<Region> nearChunk(String dimension, List<Region> all, int chunkX, int chunkZ) {
        Map<Long, List<Region>> known = chunks.computeIfAbsent(dimension, any -> new HashMap<>());
        if (known.size() >= MAX_CHUNKS) known.clear();
        return known.computeIfAbsent((long) chunkX << 32 | chunkZ & 0xFFFFFFFFL, any ->
                all.stream().filter(region -> region.touchesChunk(chunkX, chunkZ)).toList());
    }

    /** What the first region that mentions the rule says; empty when none does. */
    public static Optional<Region> deciding(List<Region> here, RegionRule rule) {
        return here.stream().filter(region -> region.decision(rule).isPresent()).findFirst();
    }

    public static Optional<LevelRange> levels(List<Region> here) {
        return here.stream().map(Region::getLevels).flatMap(Optional::stream).findFirst();
    }
}
