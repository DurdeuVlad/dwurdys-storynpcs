package net.neoforged.neoforge.event.entity.player;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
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

    /** A player has right-clicked a block, or a board of Lite, and nobody forbade it. */
    public static final class RightClickBlock extends PlayerInteractEvent {
        private final Player player;
        private final InteractionHand hand;
        private final BlockPos pos;

        public RightClickBlock(Player player, InteractionHand hand, BlockPos pos) {
            this.player = player;
            this.hand = hand;
            this.pos = pos;
        }

        public Player getEntity() { return player; }

        public InteractionHand getHand() { return hand; }

        public BlockPos getPos() { return pos; }

        /** The hand swings on the client anyway. */
        public void setCancellationResult(InteractionResult result) {}
    }
}
