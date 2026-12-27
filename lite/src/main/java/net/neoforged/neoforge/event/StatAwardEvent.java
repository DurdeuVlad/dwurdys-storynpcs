package net.neoforged.neoforge.event;

import net.minecraft.stats.Stat;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** Nothing in Lite sends this yet, so what waits for it never happens. */
public final class StatAwardEvent extends PlayerEvent {
    private final Stat<?> stat;
    private final int value;

    public StatAwardEvent(Player player, Stat<?> stat, int value) {
        super(player);
        this.stat = stat;
        this.value = value;
    }

    public Stat<?> getStat() { return stat; }

    public int getValue() { return value; }
}
