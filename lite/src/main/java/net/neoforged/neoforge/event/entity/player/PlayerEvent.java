package net.neoforged.neoforge.event.entity.player;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.Event;

public class PlayerEvent extends Event {
    private final Player player;

    public PlayerEvent(Player player) { this.player = player; }

    public Player getEntity() { return player; }

    public static class PlayerLoggedInEvent extends PlayerEvent {
        public PlayerLoggedInEvent(Player player) { super(player); }
    }

    public static class PlayerLoggedOutEvent extends PlayerEvent {
        public PlayerLoggedOutEvent(Player player) { super(player); }
    }

    public static class PlayerRespawnEvent extends PlayerEvent {
        public PlayerRespawnEvent(Player player) { super(player); }
    }

    public static class PlayerChangedDimensionEvent extends PlayerEvent {
        public PlayerChangedDimensionEvent(Player player) { super(player); }
    }

    /** From now on a player sees an entity. */
    public static class StartTracking extends PlayerEvent {
        private final Entity target;

        public StartTracking(Player player, Entity target) {
            super(player);
            this.target = target;
        }

        public Entity getTarget() { return target; }
    }

    /** From now on a player no longer sees an entity. */
    public static class StopTracking extends PlayerEvent {
        private final Entity target;

        public StopTracking(Player player, Entity target) {
            super(player);
            this.target = target;
        }

        public Entity getTarget() { return target; }
    }

    /** Nothing sends this: {@link com.storynpcs.lite.NameTitles} writes the list of players itself. */
    public static class TabListNameFormat extends PlayerEvent {
        private Component name;

        public TabListNameFormat(Player player) { super(player); }

        public Component getDisplayName() { return name; }

        public void setDisplayName(Component name) { this.name = name; }
    }
}
