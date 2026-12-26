package com.storynpcs.runtime.job;

import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/**
 * Where a builder builds. It is kept with the NPC, because the NPC walks around
 * now and the building must not follow it. The first site is where the NPC
 * stands when it gets the job.
 */
final class BuildSite {

    /** The prefix matters: only such keys survive the move of a world from Minecraft 1.20.1. */
    private static final String KEY = "storynpcs:build_site";
    /** Whoever was brought farther away than this gets a new site there. */
    static final double MOVED_AWAY = 64.0;

    private final BlockPos origin;
    private final String building;
    private boolean finished;

    private BuildSite(BlockPos origin, String building, boolean finished) {
        this.origin = origin;
        this.building = building;
        this.finished = finished;
    }

    static BuildSite of(StoryNpcEntity npc, String building) {
        String dimension = npc.level().dimension().identifier().toString();
        BlockPos home = npc.getStartPosition();
        CompoundTag saved = npc.getPersistentData().getCompoundOrEmpty(KEY);
        if (saved.getStringOr("dimension", "").equals(dimension)
                // A copy of the NPC that was placed elsewhere builds there.
                && (home == null || saved.getLongOr("home", 0) == home.asLong())) {
            BlockPos origin = BlockPos.of(saved.getLongOr("origin", 0));
            if (npc.isHired() || origin.closerToCenterThan(npc.position(), MOVED_AWAY)) {
                boolean same = saved.getStringOr("building", "").equals(building);
                return new BuildSite(origin, building, same && saved.getBooleanOr("finished", false));
            }
        }
        BuildSite site = new BuildSite(npc.blockPosition(), building, false);
        site.save(npc);
        return site;
    }

    BlockPos origin() {
        return origin;
    }

    /** Whether a building that is not kept in repair has been completed. */
    boolean isFinished() {
        return finished;
    }

    void finish(StoryNpcEntity npc) {
        finished = true;
        save(npc);
    }

    private void save(StoryNpcEntity npc) {
        CompoundTag tag = new CompoundTag();
        tag.putString("dimension", npc.level().dimension().identifier().toString());
        BlockPos home = npc.getStartPosition();
        if (home != null) {
            tag.putLong("home", home.asLong());
        }
        tag.putLong("origin", origin.asLong());
        tag.putString("building", building);
        tag.putBoolean("finished", finished);
        npc.getPersistentData().put(KEY, tag);
    }
}
