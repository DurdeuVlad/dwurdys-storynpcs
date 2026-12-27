package net.neoforged.neoforge.event.entity.player;

import net.minecraft.util.TriState;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;

public abstract class ItemEntityPickupEvent extends Event {

    /** A player touches an item that lies on the ground. */
    public static final class Pre extends ItemEntityPickupEvent {
        private final Player player;
        private final ItemEntity item;
        private TriState canPickup = TriState.DEFAULT;

        public Pre(Player player, ItemEntity item) {
            this.player = player;
            this.item = item;
        }

        public Player getPlayer() { return player; }

        public ItemEntity getItemEntity() { return item; }

        public TriState canPickup() { return canPickup; }

        public void setCanPickup(TriState canPickup) { this.canPickup = canPickup; }
    }

    /** A player gets an item that lay on the ground. */
    public static final class Post extends ItemEntityPickupEvent {
        private final Player player;
        private final ItemEntity item;
        private final ItemStack original;
        private final ItemStack current;

        /**
         * @param original what lay there before the player took some or all of it
         * @param current  what is left of it
         */
        public Post(Player player, ItemEntity item, ItemStack original, ItemStack current) {
            this.player = player;
            this.item = item;
            this.original = original;
            this.current = current;
        }

        public Player getPlayer() { return player; }

        public ItemEntity getItemEntity() { return item; }

        public ItemStack getOriginalStack() { return original; }

        public ItemStack getCurrentStack() { return current; }
    }
}
