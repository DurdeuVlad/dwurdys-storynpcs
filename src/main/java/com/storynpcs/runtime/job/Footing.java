package com.storynpcs.runtime.job;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Finds places where a worker can stand. */
final class Footing {

    private Footing() {}

    /** Solid ground below, and room for the body. */
    static boolean canStand(Level level, BlockPos pos) {
        return isFree(level, pos) && isFree(level, pos.above())
                && !level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty();
    }

    private static boolean isFree(Level level, BlockPos pos) {
        var state = level.getBlockState(pos);
        return state.getFluidState().isEmpty() && state.getCollisionShape(level, pos).isEmpty();
    }

    /** The highest place to stand in a column, from {@code up} blocks above the position to {@code down} below. */
    @Nullable
    static BlockPos inColumn(Level level, BlockPos pos, int up, int down) {
        if (!level.isLoaded(pos)) {
            return null;
        }
        for (int dy = up; dy >= -down; dy--) {
            BlockPos at = pos.offset(0, dy, 0);
            if (canStand(level, at)) {
                return at;
            }
        }
        return null;
    }
}
