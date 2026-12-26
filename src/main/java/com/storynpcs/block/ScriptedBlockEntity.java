package com.storynpcs.block;

import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.ScriptedSettings;
import com.storynpcs.domain.common.NamespacedId;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.function.UnaryOperator;

/** A block that does what scripts say. */
public class ScriptedBlockEntity extends ScriptBlockEntity<ScriptedSettings> {

    public ScriptedBlockEntity(BlockPos pos, BlockState state) {
        super(BlockKind.SCRIPTED_BLOCK, StoryBlocks.SCRIPTED_ENTITY.get(), pos, state);
    }

    @Override
    protected List<NamespacedId> scripts() { return settings().getScripts(); }

    @Override
    protected String authoredLook() { return settings().getLook(); }

    @Override
    protected BlockState fallbackLook() { return Blocks.STONE.defaultBlockState(); }

    /** Light, power and solidity are part of the block itself, so that the world knows about them. */
    public boolean change(UnaryOperator<BlockState> change) {
        BlockState changed = change.apply(getBlockState());
        if (changed != getBlockState()) level.setBlock(worldPosition, changed, Block.UPDATE_ALL);
        return true;
    }

    @Override
    protected void settingsChanged() {
        super.settingsChanged();
        if (level != null) {
            change(state -> state.setValue(ScriptedBlock.LIGHT, settings().getLight())
                    .setValue(ScriptedBlock.POWER, settings().getPower())
                    .setValue(ScriptedBlock.SOLID, settings().isSolid()));
        }
    }
}
