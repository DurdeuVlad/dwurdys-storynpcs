package com.storynpcs.block;

import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.RedstoneSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Gives a signal while a player who meets the conditions is near. */
public class RedstoneBlockEntity extends StoryBlockEntity<RedstoneSettings> {

    public RedstoneBlockEntity(BlockPos pos, BlockState state) {
        super(BlockKind.REDSTONE_BLOCK, StoryBlocks.REDSTONE_ENTITY.get(), pos, state);
    }

    @Override
    public void serverTick(ServerLevel level) {
        if (!isTimeToLook(level)) return;
        boolean on = getBlockState().getValue(PlayerSignalBlock.POWERED);
        boolean wanted = isAnybody(level, player -> settings().reaches(player.getX() - worldPosition.getX() - 0.5,
                player.getY() - worldPosition.getY(), player.getZ() - worldPosition.getZ() - 0.5, on),
                settings().getConditions());
        if (wanted != on) {
            level.setBlock(worldPosition, getBlockState().setValue(PlayerSignalBlock.POWERED, wanted), Block.UPDATE_ALL);
        }
    }

    @Override
    protected BlockOutline makeOutline() {
        RedstoneSettings settings = settings();
        return settings.isBox()
                ? BlockOutline.box(-settings.getOnX(), -settings.getOnY(), -settings.getOnZ(),
                        2 * settings.getOnX() + 1, 2 * settings.getOnY() + 1, 2 * settings.getOnZ() + 1)
                : BlockOutline.ball(settings.getOnDistance());
    }
}
