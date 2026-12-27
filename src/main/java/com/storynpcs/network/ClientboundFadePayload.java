package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: the screen goes black, stays so, and clears up again. All in ticks. */
public record ClientboundFadePayload(int toBlack, int black, int clearing) implements CustomPacketPayload {

    /** How long a player waits for the black screen before a place changes around them. */
    public static final int TICKS_TO_BLACK = 8;

    public static final Type<ClientboundFadePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "fade"));

    public static final StreamCodec<FriendlyByteBuf, ClientboundFadePayload> STREAM_CODEC =
            StreamCodec.of((buffer, payload) -> {
                buffer.writeVarInt(payload.toBlack);
                buffer.writeVarInt(payload.black);
                buffer.writeVarInt(payload.clearing);
            }, buffer -> new ClientboundFadePayload(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt()));

    /** Long enough for the new blocks to be drawn. */
    public static ClientboundFadePayload ofChange() { return new ClientboundFadePayload(TICKS_TO_BLACK, 14, 14); }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
