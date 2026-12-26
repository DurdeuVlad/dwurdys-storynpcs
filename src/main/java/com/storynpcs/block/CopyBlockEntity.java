package com.storynpcs.block;

import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.CopySettings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

/** Marks a part of the world to be saved as a building; {@link com.storynpcs.service.BuildingCopier} does it. */
public class CopyBlockEntity extends StoryBlockEntity<CopySettings> {

    private static final String SAVED_AS = "SavedAs";

    /** The name this block last saved under; it may write that file again without asking. */
    private String savedAs = "";

    public CopyBlockEntity(BlockPos pos, BlockState state) {
        super(BlockKind.COPY_BLOCK, StoryBlocks.COPY_ENTITY.get(), pos, state);
    }

    public String savedAs() { return savedAs; }

    public void setSavedAs(String name) {
        savedAs = name;
        setChanged();
    }

    /** The corner with the lowest coordinates. */
    public BlockPos origin() {
        return worldPosition.offset(settings().getOffsetX(), settings().getOffsetY(), settings().getOffsetZ());
    }

    @Override
    protected BlockOutline makeOutline() {
        CopySettings settings = settings();
        return BlockOutline.box(settings.getOffsetX(), settings.getOffsetY(), settings.getOffsetZ(),
                settings.getWidth(), settings.getHeight(), settings.getLength());
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!savedAs.isEmpty()) tag.putString(SAVED_AS, savedAs);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        savedAs = tag.getString(SAVED_AS);
    }
}
