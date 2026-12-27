package net.neoforged.neoforge.event.entity.player;

import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.Event;

public abstract class PlayerXpEvent extends Event {
    /** A player is about to get experience. */
    public static final class XpChange extends PlayerXpEvent {
        private final Player player;
        private final int amount;

        public XpChange(Player player, int amount) {
            this.player = player;
            this.amount = amount;
        }

        public Player getEntity() { return player; }

        public int getAmount() { return amount; }
    }
}
