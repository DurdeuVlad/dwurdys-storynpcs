package com.storynpcs.lite.window;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Gives the mod what a player clicked, as the message its own client would have sent. */
public record Answers(PayloadRegistrar mod) {
    public void send(ServerPlayer player, CustomPacketPayload answer) {
        mod.handler(answer.type()).accept(answer, new IPayloadContext(player));
    }
}
