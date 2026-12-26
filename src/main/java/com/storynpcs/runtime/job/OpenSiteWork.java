package com.storynpcs.runtime.job;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.block.BuilderBlockEntity;
import com.storynpcs.domain.job.JobConfig;
import com.storynpcs.domain.schematic.SchematicStore;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;

/** A builder without a building of its own: works wherever a builder block nearby wants NPCs, one after the other. */
final class OpenSiteWork implements NpcWork {

    /** How far a builder goes to a builder block. */
    static final double RANGE = 48;
    private static final int LOOK_PERIOD = 40;

    private final StoryNpcEntity npc;
    private final ServerLevel level;
    private final JobConfig job;

    private BuilderBlockEntity block;
    /** Kept after the building is done, because it knows where not to stand. */
    private BuilderWork work;
    private long lookAt;

    OpenSiteWork(StoryNpcEntity npc, ServerLevel level, JobConfig job) {
        this.npc = npc;
        this.level = level;
        this.job = job;
    }

    @Override
    @Nullable
    public BlockPos next(long now) {
        if (block == null || !block.wantsBuilders()) {
            if (block != null) {
                work.close();
                block = null;
            }
            if (now < lookAt) return null;
            lookAt = now + LOOK_PERIOD;
            find();
        }
        return block == null ? null : work.next(now);
    }

    private void find() {
        StoryNpcs mod = StoryNpcsAccess.mod(level);
        if (mod == null) return;
        BuilderBlockEntity nearest = mod.getStoryBlocks().in(level, BuilderBlockEntity.class).stream()
                .filter(BuilderBlockEntity::wantsBuilders)
                .filter(open -> open.getBlockPos().closerToCenterThan(npc.position(), RANGE))
                .min(Comparator.comparingDouble(open -> open.getBlockPos().distSqr(npc.blockPosition()))).orElse(null);
        if (nearest == null) return;
        SchematicStore.load(level.getServer(), nearest.settings().getBuilding().getPath()).schematic()
                .ifPresent(schematic -> {
                    block = nearest;
                    work = new BuilderWork(npc, level, schematic, BuildSite.at(nearest), job,
                            mod.getSchematicBuildService());
                });
    }

    @Override
    public long place(BlockPos target) { return work.place(target); }

    @Override
    public boolean isInReach(BlockPos target) { return work.isInReach(target); }

    @Override
    public List<BlockPos> standsFor(BlockPos target) { return work.standsFor(target); }

    @Override
    public int work(BlockPos target, long now) { return work.work(target, now); }

    @Override
    public void workInPlace(int ticks, long now) {
        next(now);
        if (block != null) work.workInPlace(ticks, now);
    }

    @Override
    public BlockPos restingPlace(BlockPos post) { return work == null ? post : work.restingPlace(post); }

    @Override
    public void close() {
        if (work != null) work.close();
    }
}
