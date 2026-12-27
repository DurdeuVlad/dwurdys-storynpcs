package net.neoforged.neoforge.event.entity.player;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** A player wants to go to bed. */
public final class CanPlayerSleepEvent extends PlayerEvent {
    private Player.BedSleepingProblem problem;

    public CanPlayerSleepEvent(Player player) { super(player); }

    public Level getLevel() { return getEntity().level(); }

    public Player.BedSleepingProblem getProblem() { return problem; }

    public void setProblem(Player.BedSleepingProblem problem) { this.problem = problem; }
}
