package com.storynpcs.runtime.job;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * Block changes for a crowd of builders. With {@link Block#UPDATE_CLIENTS} the
 * game asks every loaded mob, for every single block, whether its path is
 * affected: with 500 NPCs that was the largest cost of building. Here clients
 * are told directly, and only mobs near the building look at their paths, once
 * for all blocks of one swing.
 */
final class BlockWork {

    /** Neighbors of neighbors that may change with a block, like a row of fences or a tall wall. */
    private static final int CHAIN = 2;
    /** Mobs farther away notice a new wall when they get there. */
    private static final double NEAR = 12;

    private BlockWork() {}

    static void set(ServerLevel level, BlockPos pos, BlockState state) {
        Direction[] sides = Direction.values();
        BlockState[] before = new BlockState[sides.length];
        for (Direction side : sides) {
            before[side.ordinal()] = level.getBlockState(pos.relative(side));
        }
        level.setBlock(pos, state, Block.UPDATE_NEIGHBORS);
        tell(level, pos);
        for (Direction side : sides) {
            BlockPos next = pos.relative(side);
            if (level.getBlockState(next) != before[side.ordinal()]) {
                tellAround(level, next, CHAIN);
            }
        }
    }

    private static void tellAround(ServerLevel level, BlockPos pos, int depth) {
        tell(level, pos);
        if (depth > 0) {
            for (Direction side : Direction.values()) {
                tellAround(level, pos.relative(side), depth - 1);
            }
        }
    }

    private static void tell(ServerLevel level, BlockPos pos) {
        level.getChunkSource().blockChanged(pos);
        // Otherwise new paths lead through the new wall.
        level.getPathTypeCache().invalidate(pos);
    }

    /** Mobs around these blocks look for another way if one of them stands on theirs. */
    static void checkPaths(ServerLevel level, List<BlockPos> changed) {
        if (changed.isEmpty()) {
            return;
        }
        AABB box = new AABB(changed.get(0));
        for (BlockPos pos : changed) {
            box = box.minmax(new AABB(pos));
        }
        for (Mob mob : level.getEntitiesOfClass(Mob.class, box.inflate(NEAR), mob -> mob.getNavigation().isInProgress())) {
            for (BlockPos pos : changed) {
                if (mob.getNavigation().shouldRecomputePath(pos)) {
                    mob.getNavigation().recomputePath();
                    break;
                }
            }
        }
    }
}
