package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Opens the animations on an operator's screen; {@code animationId} is the one to edit, "" shows all of them. */
public record ClientboundAnimationEditorPayload(String animationId) implements CustomPacketPayload {

    public static final Type<ClientboundAnimationEditorPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "animation_editor"));

    public static final StreamCodec<ByteBuf, ClientboundAnimationEditorPayload> STREAM_CODEC =
            MutationProtocolCodecs.versioned(StreamCodec.composite(
                    MutationProtocolCodecs.ID_CODEC, ClientboundAnimationEditorPayload::animationId,
                    ClientboundAnimationEditorPayload::new));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
