package com.storynpcs.block;

import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.DoorSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.script.ScriptHook;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** The lower half of a door: who may open it, what it looks like, and its scripts. */
public class DoorBlockEntity extends ScriptBlockEntity<DoorSettings> {

    private static final long OPEN = Long.MAX_VALUE;

    /** When it closes by itself; found out again after loading. */
    private long closeAt = OPEN;

    public DoorBlockEntity(BlockPos pos, BlockState state) {
        super(BlockKind.SCRIPTED_DOOR, StoryBlocks.DOOR_ENTITY.get(), pos, state);
    }

    @Override
    protected List<NamespacedId> scripts() { return settings().getScripts(); }

    @Override
    protected String authoredLook() { return settings().getLook().toString(); }

    @Override
    protected boolean canLookLike(BlockState state) {
        return state.getBlock() instanceof DoorBlock && !(state.getBlock() instanceof StoryDoorBlock);
    }

    @Override
    protected BlockState fallbackLook() { return Blocks.OAK_DOOR.defaultBlockState(); }

    /** Whether this player may open and close it by hand. A door with unreadable settings stays shut. */
    public boolean mayUse(ServerPlayer player) {
        return player.isCreative() || !isUnread() && meets(player, settings().getConditions());
    }

    public boolean isOpen() { return getBlockState().getValue(DoorBlock.OPEN); }

    public boolean open(boolean open) {
        ((StoryDoorBlock) getBlockState().getBlock()).setOpen(null, level, getBlockState(), worldPosition, open);
        return true;
    }

    /** Called after the door has moved. */
    void moved(ServerPlayer by) {
        closeAt = OPEN;
        dispatch(ScriptHook.DOOR, by);
    }

    @Override
    public void serverTick(ServerLevel level) {
        super.serverTick(level);
        int seconds = settings().getCloseAfter();
        // What a redstone signal holds open stays open.
        if (seconds == 0 || !isOpen() || getBlockState().getValue(DoorBlock.POWERED)) {
            closeAt = OPEN;
        } else if (closeAt == OPEN) {
            closeAt = level.getGameTime() + seconds * 20L;
        } else if (level.getGameTime() >= closeAt) {
            open(false);
        }
    }
}
