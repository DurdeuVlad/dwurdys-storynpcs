package net.neoforged.neoforge.event.entity.player;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** Nothing sends this: only dungeons ask for it, which Lite does not have. */
public final class CanPlayerSleepEvent extends PlayerEvent {
    public CanPlayerSleepEvent(Player player) { super(player); }

    public Level getLevel() { return getEntity().level(); }

    public void setProblem(Player.BedSleepingProblem problem) {}
}
