package net.neoforged.neoforge.event.tick;

import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.Event;

public abstract class ServerTickEvent extends Event {
    public static class Post extends ServerTickEvent {
        private final MinecraftServer server;

        public Post(MinecraftServer server) { this.server = server; }

        public MinecraftServer getServer() { return server; }
    }
}
