package com.storynpcs.runtime;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

/** Where the open ground of a column is, also in dimensions with a roof over them. */
public final class OpenGround {

    private OpenGround() {}

    /**
     * The surface; under a roof, as in the Nether, the lowest floor above the lava. Its chunk must be loaded.
     *
     * @return where somebody would stand
     */
    public static BlockPos at(ServerLevel level, int x, int z) {
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
        if (!level.dimensionType().hasCeiling()) return top;
        BlockPos lava = top.atY(level.getChunkSource().getGenerator().getSeaLevel());
        for (BlockPos pos = lava; pos.getY() < top.getY() - 2; pos = pos.above()) {
            if (isRoom(level, pos)) return pos;
        }
        return lava;
    }

    /** A firm block below, and room for a person. */
    public static boolean isRoom(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                && level.getFluidState(pos).isEmpty()
                && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty();
    }
}
