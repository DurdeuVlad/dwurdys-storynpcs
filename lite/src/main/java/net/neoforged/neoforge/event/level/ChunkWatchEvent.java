package net.neoforged.neoforge.event.level;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.Event;

public abstract class ChunkWatchEvent extends Event {
    /** A chunk is on its way to a player. */
    public static final class Sent extends ChunkWatchEvent {
        private final ServerPlayer player;
        private final ChunkPos pos;

        public Sent(ServerPlayer player, ChunkPos pos) {
            this.player = player;
            this.pos = pos;
        }

        public ServerPlayer getPlayer() { return player; }

        public ChunkPos getPos() { return pos; }
    }
}
