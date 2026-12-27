package net.neoforged.neoforge.event.entity.player;

import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;

public abstract class ItemEntityPickupEvent extends Event {

    /** Nothing in Lite sends this yet, so what waits for it never happens. */
    public static final class Post extends ItemEntityPickupEvent {
        private final Player player;
        private final ItemEntity item;
        private final ItemStack original;

        /** @param original what lay there before the player took some or all of it */
        public Post(Player player, ItemEntity item, ItemStack original) {
            this.player = player;
            this.item = item;
            this.original = original;
        }

        public Player getPlayer() { return player; }

        public ItemEntity getItemEntity() { return item; }

        public ItemStack getOriginalStack() { return original; }

        public ItemStack getCurrentStack() { return item.getItem(); }
    }
}
