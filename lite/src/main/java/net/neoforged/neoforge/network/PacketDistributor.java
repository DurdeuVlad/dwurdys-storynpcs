package net.neoforged.neoforge.network;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.BiConsumer;

/** Everything the mod wants a player to see comes through here. */
public final class PacketDistributor {
    private static BiConsumer<ServerPlayer, CustomPacketPayload> screen = (player, payload) -> {};

    private PacketDistributor() {}

    public static void setScreen(BiConsumer<ServerPlayer, CustomPacketPayload> show) { screen = show; }

    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload payload, CustomPacketPayload... more) {
        screen.accept(player, payload);
        for (CustomPacketPayload next : more) screen.accept(player, next);
    }
}
