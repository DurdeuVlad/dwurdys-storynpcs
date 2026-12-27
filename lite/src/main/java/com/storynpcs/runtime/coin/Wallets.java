package com.storynpcs.runtime.coin;

import com.storynpcs.StoryNpcs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;

import java.util.UUID;

/** Replaces the mod's class of this name: Lite has no coins yet, see {@link com.storynpcs.item.Coins}. */
public final class Wallets {
    public Wallets(StoryNpcs mod) {}

    public void register(IEventBus events) {}

    public void onJoin(ServerPlayer player) {}

    public void pay(MinecraftServer server, UUID playerId, int amount) {}

    public static void savePlayer(ServerPlayer player) {}
}
