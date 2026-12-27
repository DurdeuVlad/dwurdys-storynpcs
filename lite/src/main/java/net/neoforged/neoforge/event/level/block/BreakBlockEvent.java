package net.neoforged.neoforge.event.level.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.Event;

/** A player is about to break a block. */
public final class BreakBlockEvent extends Event {
    private final Player player;
    private final BlockPos pos;

    public BreakBlockEvent(Player player, BlockPos pos) {
        this.player = player;
        this.pos = pos;
    }

    public Player getPlayer() { return player; }

    public BlockPos getPos() { return pos; }
}
