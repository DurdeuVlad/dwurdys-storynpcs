package net.neoforged.neoforge.network.handling;

import net.minecraft.world.entity.player.Player;

import java.util.concurrent.CompletableFuture;

/** Handlers are called on the server thread already. */
public record IPayloadContext(Player player) {
    public CompletableFuture<Void> enqueueWork(Runnable work) {
        work.run();
        return CompletableFuture.completedFuture(null);
    }
}
