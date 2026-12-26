package com.storynpcs.block;

import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.BorderSettings;
import com.storynpcs.domain.block.BorderWall;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

/** An invisible wall; {@link com.storynpcs.runtime.block.BorderGuard} keeps players from passing it. */
public class BorderBlockEntity extends StoryBlockEntity<BorderSettings> {

    private BorderWall wall;

    public BorderBlockEntity(BlockPos pos, BlockState state) {
        super(BlockKind.BORDER, StoryBlocks.BORDER_ENTITY.get(), pos, state);
    }

    /** The wall runs to the left and right of whoever placed the block. */
    public BorderWall wall() {
        if (wall == null) {
            wall = BorderWall.of(worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(),
                    getBlockState().getValue(BorderBlock.FACING).getAxis() == Direction.Axis.Z,
                    settings().getWidth(), settings().getHeight());
        }
        return wall;
    }

    @Override
    protected void settingsChanged() { wall = null; }

    /** Also when a command changes the data. */
    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        wall = null;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void setBlockState(BlockState state) {
        super.setBlockState(state);
        wall = null;
    }

    @Override
    protected BlockOutline makeOutline() {
        BorderWall wall = wall();
        return BlockOutline.box((int) wall.minX() - worldPosition.getX(), 0, (int) wall.minZ() - worldPosition.getZ(),
                (int) (wall.maxX() - wall.minX()), settings().getHeight(), (int) (wall.maxZ() - wall.minZ()));
    }
}
