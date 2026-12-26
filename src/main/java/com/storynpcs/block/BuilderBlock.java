package com.storynpcs.block;

import org.jetbrains.annotations.Nullable;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Puts up a building beside it. */
public class BuilderBlock extends AuthorBlock {

    public BuilderBlock(Properties properties) { super(properties, BuilderBlockEntity::new); }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor,
                                   @Nullable Orientation orientation, boolean movedByPiston) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof BuilderBlockEntity builder) {
            builder.signal(level.hasNeighborSignal(pos));
        }
    }
}
