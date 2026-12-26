package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client to server: an NPC in view wears this painted skin, and the client does not have it yet. */
public record ServerboundSkinRequestPayload(String id) implements CustomPacketPayload {

    public static final Type<ServerboundSkinRequestPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "skin_request"));

    public static final StreamCodec<ByteBuf, ServerboundSkinRequestPayload> STREAM_CODEC =
            MutationProtocolCodecs.ID_CODEC.map(ServerboundSkinRequestPayload::new, ServerboundSkinRequestPayload::id);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
