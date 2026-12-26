package com.storynpcs.block;

import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.LocationSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

/** A place that quests know by its name. */
public class LocationBlockEntity extends StoryBlockEntity<LocationSettings> {

    public LocationBlockEntity(BlockPos pos, BlockState state) {
        super(BlockKind.QUEST_LOCATION, StoryBlocks.LOCATION_ENTITY.get(), pos, state);
    }

    public boolean isAt(ServerPlayer player) {
        double range = settings().getRange() + 0.5;
        return player.position().distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY(),
                worldPosition.getZ() + 0.5) <= range * range;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        com.storynpcs.runtime.quest.Whereabouts.remember(this);
    }

    /** Also reached by /setblock and /data, which change a block that is already in the world. */
    @Override
    protected void loadAdditional(net.minecraft.nbt.CompoundTag tag,
                                  net.minecraft.core.HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        com.storynpcs.runtime.quest.Whereabouts.remember(this);
    }

    @Override
    protected void settingsChanged() { com.storynpcs.runtime.quest.Whereabouts.remember(this); }

    @Override
    protected BlockOutline makeOutline() { return BlockOutline.ball(settings().getRange()); }
}
