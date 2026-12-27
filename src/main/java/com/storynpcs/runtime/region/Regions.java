package com.storynpcs.runtime.region;

import com.storynpcs.StoryNpcs;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.level.LevelRange;
import com.storynpcs.domain.quest.GuideSpot;
import com.storynpcs.domain.region.Region;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.region.RegionIndex;
import com.storynpcs.domain.region.RegionRule;
import com.storynpcs.dungeon.DungeonLand;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The regions of the world, by place. Server thread only. */
public final class Regions {

    private final StoryNpcs mod;
    private RegionIndex index = new RegionIndex(List.of());
    private long madeAt = -1;
    /** Staff who want to be treated like everybody else, until they leave. */
    private final Set<UUID> likeOthers = new HashSet<>();

    public Regions(StoryNpcs mod) {
        this.mod = mod;
    }

    private RegionIndex index() {
        long changes = mod.getRegistry().regionChanges();
        if (changes != madeAt) {
            index = new RegionIndex(mod.getRegistry().getAllRegions());
            madeAt = changes;
        }
        return index;
    }

    /** Whether there is any region to ask about. */
    public boolean inUse() { return hasOwn() || mod.getDungeons().isPlayed(); }

    private boolean hasOwn() { return ServerSettings.REGIONS_ENABLED.get() && !index().isEmpty(); }

    /** The regions at a place, the one that decides first. */
    public List<Region> at(Level level, BlockPos place) {
        var dungeon = mod.getDungeons().regionAt(level, place);
        if (dungeon.isPresent()) return List.of(dungeon.get());
        return hasOwn() ? index().at(level.dimension().identifier().toString(), place.getX(), place.getY(), place.getZ())
                : List.of();
    }

    public boolean isIn(Level level, BlockPos place, String regionId) {
        return at(level, place).stream().anyMatch(region -> region.getId().toString().equals(regionId));
    }

    public boolean isIn(ServerPlayer player, String regionId) {
        return isIn(player.level(), player.blockPosition(), regionId);
    }

    /**
     * Whether something at a place counts for what is limited to a region. A region that is gone, or
     * regions being turned off, must not leave anybody with something they can never do.
     */
    public boolean counts(Level level, BlockPos place, String regionId) {
        return regionId.isBlank() || !ServerSettings.REGIONS_ENABLED.get()
                || NamespacedId.parse(regionId).flatMap(mod.getRegistry()::getRegion)
                        .filter(Region::isEnabled).isEmpty()
                || isIn(level, place, regionId);
    }

    /** The levels that NPCs have at a place; empty where no region says any. */
    public Optional<LevelRange> levelsAt(Level level, BlockPos place) {
        return RegionIndex.levels(at(level, place));
    }

    /** The region that forbids something at a place; empty where it is allowed. */
    public Optional<Region> forbidding(Level level, BlockPos place, RegionRule rule) {
        if (!ServerSettings.REGIONS_RULES.get() && !DungeonLand.isDungeon(level)) return Optional.empty();
        return RegionIndex.deciding(at(level, place), rule)
                .filter(region -> region.decision(rule).orElseThrow() == RegionRule.Decision.DENY);
    }

    /** Where to go to be in a region: the nearest of its areas. */
    public Optional<GuideSpot> spotOf(ServerPlayer player, String regionId) {
        Region region = NamespacedId.parse(regionId).flatMap(mod.getRegistry()::getRegion).orElse(null);
        if (region == null || region.isWholeDimension() || !region.isEnabled()) return Optional.empty();
        String dimension = region.getDimension().toString();
        return region.getAreas().stream().map(area -> spot(dimension, area, player.getY()))
                .min(java.util.Comparator.comparingDouble(spot -> player.distanceToSqr(spot.x(), spot.y(), spot.z())));
    }

    private static GuideSpot spot(String dimension, RegionArea area, double height) {
        return new GuideSpot(dimension, (area.x1() + area.x2() + 1) / 2.0, Mth.clamp(height, area.y1(), area.y2()),
                (area.z1() + area.z2() + 1) / 2.0,
                Math.max(1, Math.min(area.x2() - area.x1() + 1, area.z2() - area.z1() + 1) / 2.0));
    }

    // ---- staff ----

    /** Whether limits and rules do not count for a player. */
    public boolean isFree(ServerPlayer player) {
        // Staff who play a dungeon should not take its walls apart by mistake.
        if (DungeonLand.isDungeon(player.level()) && !player.isCreative()) return false;
        return ServerSettings.REGIONS_STAFF_BYPASS.get() && !likeOthers.contains(player.getUUID())
                && com.storynpcs.permission.Right.REGIONS.has(player);
    }

    /** Lets staff try out what other players may do. */
    public void setTreatedLikeOthers(ServerPlayer player, boolean likeOthers) {
        if (likeOthers) this.likeOthers.add(player.getUUID()); else this.likeOthers.remove(player.getUUID());
    }

    void forget(UUID player) { likeOthers.remove(player); }

    public void clear() { likeOthers.clear(); }
}
