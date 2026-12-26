package com.storynpcs.runtime.job;

import com.storynpcs.block.BuilderBlockEntity;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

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

    /** The builder block that wants the building, or null when the NPC has its own. */
    @Nullable
    private final BuilderBlockEntity block;

    private BuildSite(BlockPos origin, String building, boolean finished, @Nullable BuilderBlockEntity block) {
        this.origin = origin;
        this.building = building;
        this.finished = finished;
        this.block = block;
    }

    /** The place that a builder block marks. */
    static BuildSite at(BuilderBlockEntity block) {
        return new BuildSite(block.origin(), block.settings().getBuilding().getPath(), false, block);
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
                return new BuildSite(origin, building, same && saved.getBooleanOr("finished", false), null);
            }
        }
        BuildSite site = new BuildSite(npc.blockPosition(), building, false, null);
        site.save(npc);
        return site;
    }

    BlockPos origin() {
        return origin;
    }

    String building() {
        return building;
    }

    /** Whether the NPC builds here because of its own job, not for a builder block. */
    boolean isOwn() {
        return block == null;
    }

    /** Quarter turns clockwise. */
    int turns() {
        return block == null ? 0 : block.settings().getTurns();
    }

    boolean isKeptInRepair(boolean maintain) {
        return maintain && block == null;
    }

    /** Whether a building that is not kept in repair has been completed. */
    boolean isFinished() {
        return block == null ? finished : !block.wantsBuilders();
    }

    void finish(StoryNpcEntity npc) {
        if (block != null) {
            block.finish();
            return;
        }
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
