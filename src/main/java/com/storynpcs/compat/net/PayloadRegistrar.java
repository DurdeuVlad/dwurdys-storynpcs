package com.storynpcs.compat.net;

import io.netty.buffer.ByteBuf;
import net.minecraft.world.entity.player.Player;

import java.util.function.BiConsumer;

/** Registers the packets of this mod. Same calls as NeoForge's class of that name. */
public final class PayloadRegistrar {

    /** Who sent the packet, and how to continue on the game thread. */
    public interface Context {
        /** The sending player on the server; whoever plays on the client. Ask on the game thread there. */
        Player player();

        void enqueueWork(Runnable work);
    }

    PayloadRegistrar() {}

    public <T extends CustomPacketPayload> void playToServer(
            CustomPacketPayload.Type<T> type, StreamCodec<? super ByteBuf, T> codec, BiConsumer<T, Context> handler) {
        PayloadChannel.register(type, codec, handler, true);
    }

    public <T extends CustomPacketPayload> void playToClient(
            CustomPacketPayload.Type<T> type, StreamCodec<? super ByteBuf, T> codec, BiConsumer<T, Context> handler) {
        PayloadChannel.register(type, codec, handler, false);
    }
}
