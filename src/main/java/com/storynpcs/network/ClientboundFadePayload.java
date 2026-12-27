package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import com.storynpcs.compat.net.ByteBufCodecs;
import com.storynpcs.compat.net.StreamCodec;
import com.storynpcs.compat.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: the screen goes black, stays so, and clears up again. All in ticks. */
public record ClientboundFadePayload(int toBlack, int black, int clearing) implements CustomPacketPayload {

    /** How long a player waits for the black screen before a place changes around them. */
    public static final int TICKS_TO_BLACK = 8;

    public static final Type<ClientboundFadePayload> TYPE =
            new Type<>(new ResourceLocation(StoryNpcs.MOD_ID, "fade"));

    public static final StreamCodec<ByteBuf, ClientboundFadePayload> STREAM_CODEC =
            ByteBufCodecs.friendly((buffer, payload) -> {
                buffer.writeVarInt(payload.toBlack);
                buffer.writeVarInt(payload.black);
                buffer.writeVarInt(payload.clearing);
            }, buffer -> new ClientboundFadePayload(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt()));

    /** Long enough for the new blocks to be drawn. */
    public static ClientboundFadePayload ofChange() { return new ClientboundFadePayload(TICKS_TO_BLACK, 14, 14); }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
