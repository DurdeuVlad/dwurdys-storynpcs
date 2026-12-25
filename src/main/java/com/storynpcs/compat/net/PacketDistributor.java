package com.storynpcs.compat.net;

import net.minecraft.server.level.ServerPlayer;

/** Sends packets of this mod. Same calls as NeoForge's class of that name. */
public final class PacketDistributor {

    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        PayloadChannel.sendToPlayer(player, payload);
    }

    public static void sendToServer(CustomPacketPayload payload) {
        PayloadChannel.sendToServer(payload);
    }

    /** Whether the player's game has this mod; false for test players. */
    public static boolean canReceive(ServerPlayer player) {
        return PayloadChannel.canReceive(player);
    }

    private PacketDistributor() {}
}
