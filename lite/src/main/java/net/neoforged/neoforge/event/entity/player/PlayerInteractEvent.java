package net.neoforged.neoforge.event.entity.player;

import net.minecraft.core.BlockPos;
import net.minecraft.util.TriState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;

public abstract class PlayerInteractEvent extends Event {
    /** A player right-clicks an entity. */
    public static final class EntityInteract extends PlayerInteractEvent {
        private final Player player;
        private final InteractionHand hand;
        private final Entity target;

        public EntityInteract(Player player, InteractionHand hand, Entity target) {
            this.player = player;
            this.hand = hand;
            this.target = target;
        }

        public Player getEntity() { return player; }

        public InteractionHand getHand() { return hand; }

        public Entity getTarget() { return target; }

        /** The hand swings on the client anyway. */
        public void setCancellationResult(InteractionResult result) {}
    }

    /** A player clicks a block. */
    private abstract static class BlockClick extends PlayerInteractEvent {
        private final Player player;
        private final InteractionHand hand;
        private final BlockPos pos;

        BlockClick(Player player, InteractionHand hand, BlockPos pos) {
            this.player = player;
            this.hand = hand;
            this.pos = pos;
        }

        public Player getEntity() { return player; }

        public InteractionHand getHand() { return hand; }

        public BlockPos getPos() { return pos; }

        public ItemStack getItemStack() { return player.getItemInHand(hand); }

        /** The hand swings on the client anyway. */
        public void setCancellationResult(InteractionResult result) {}
    }

    /** A player has right-clicked a block, or a board of Lite, and nobody forbade it. */
    public static final class RightClickBlock extends BlockClick {
        private TriState useBlock = TriState.DEFAULT;

        public RightClickBlock(Player player, InteractionHand hand, BlockPos pos) { super(player, hand, pos); }

        public TriState getUseBlock() { return useBlock; }

        public void setUseBlock(TriState useBlock) { this.useBlock = useBlock; }
    }

    /** A player begins to hit a block. */
    public static final class LeftClickBlock extends BlockClick {
        public enum Action { START }

        public LeftClickBlock(Player player, BlockPos pos) { super(player, InteractionHand.MAIN_HAND, pos); }

        public Action getAction() { return Action.START; }
    }

    /** A player uses what they hold, on nothing that the game knows. */
    public static final class RightClickItem extends PlayerInteractEvent {
        private final Player player;
        private final InteractionHand hand;

        public RightClickItem(Player player, InteractionHand hand) {
            this.player = player;
            this.hand = hand;
        }

        public Player getEntity() { return player; }

        public ItemStack getItemStack() { return player.getItemInHand(hand); }

        public void setCancellationResult(InteractionResult result) {}
    }
}
