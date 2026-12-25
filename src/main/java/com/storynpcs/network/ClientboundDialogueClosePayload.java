package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import com.storynpcs.compat.net.StreamCodec;
import com.storynpcs.compat.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ClientboundDialogueClosePayload() implements CustomPacketPayload {
    public static final Type<ClientboundDialogueClosePayload> TYPE =
            new Type<>(new ResourceLocation(StoryNpcs.MOD_ID, "dialogue_close"));

    public static final ClientboundDialogueClosePayload INSTANCE = new ClientboundDialogueClosePayload();

    public static final StreamCodec<ByteBuf, ClientboundDialogueClosePayload> STREAM_CODEC =
            MutationProtocolCodecs.versioned(StreamCodec.unit(INSTANCE));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
