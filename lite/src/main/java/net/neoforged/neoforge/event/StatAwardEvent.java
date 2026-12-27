package net.neoforged.neoforge.event;

import net.minecraft.stats.Stat;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** A player is about to have done something one more time, such as crafting an item. */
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
