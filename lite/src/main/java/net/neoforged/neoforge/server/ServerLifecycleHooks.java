package net.neoforged.neoforge.server;

import net.minecraft.server.MinecraftServer;

public final class ServerLifecycleHooks {
    private ServerLifecycleHooks() {}

    public static MinecraftServer getCurrentServer() { return MinecraftServer.getServer(); }
}
