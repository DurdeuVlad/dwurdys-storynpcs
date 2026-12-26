package com.storynpcs.lite.window;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;

/** Tells a client who rides on what, also where the server itself knows nothing of it. */
final class Riders {
    private Riders() {}

    static ClientboundSetPassengersPacket of(int vehicle, int... riders) {
        var numbers = new FriendlyByteBuf(Unpooled.buffer());
        numbers.writeVarInt(vehicle);
        numbers.writeVarIntArray(riders);
        return ClientboundSetPassengersPacket.STREAM_CODEC.decode(numbers);
    }
}
