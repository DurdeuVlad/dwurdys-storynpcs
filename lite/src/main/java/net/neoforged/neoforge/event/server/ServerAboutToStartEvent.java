package net.neoforged.neoforge.event.server;

import net.minecraft.server.MinecraftServer;

public class ServerAboutToStartEvent extends net.neoforged.bus.api.Event {
    private final MinecraftServer server;

    public ServerAboutToStartEvent(MinecraftServer server) {
        this.server = server;
    }

    public MinecraftServer getServer() { return server; }
}
