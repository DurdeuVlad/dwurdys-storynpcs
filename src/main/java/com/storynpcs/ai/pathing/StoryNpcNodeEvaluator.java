package com.storynpcs.ai.pathing;

import com.storynpcs.runtime.site.SiteSight;
import com.storynpcs.runtime.site.SiteView;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.Nullable;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

/**
 * Enhanced walk node evaluator for StoryNPCs with door clearance and hazard avoidance.
 */
public class StoryNpcNodeEvaluator extends WalkNodeEvaluator {

    public StoryNpcNodeEvaluator() {
        super();
        this.setCanPassDoors(true);
        this.setCanOpenDoors(true);
    }

    // ---- places that look different to this NPC ----

    @Override
    public void prepare(PathNavigationRegion world, Mob mob) {
        super.prepare(world, mob);
        SiteView view = SiteSight.of(mob);
        if (view != null) this.level = new SeenRegion(world, mob, view);
    }

    private static final class SeenRegion extends PathNavigationRegion {
        private final PathNavigationRegion world;
        private final BlockGetter seen;

        SeenRegion(PathNavigationRegion world, Mob mob, SiteView view) {
            super(mob.level(), mob.blockPosition(), mob.blockPosition());
            this.world = world;
            this.seen = view.over(world);
        }

        @Override
        public BlockState getBlockState(BlockPos pos) { return seen.getBlockState(pos); }

        @Override
        public FluidState getFluidState(BlockPos pos) { return seen.getFluidState(pos); }

        @Override
        public @Nullable BlockEntity getBlockEntity(BlockPos pos) { return seen.getBlockEntity(pos); }

        @Override
        public BlockGetter getChunkForCollisions(int x, int z) { return world.getChunkForCollisions(x, z); }
    }
}
