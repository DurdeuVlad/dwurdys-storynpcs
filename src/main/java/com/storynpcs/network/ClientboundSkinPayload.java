package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.skin.SkinPng;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: a painted skin as a PNG file, empty when this server has none by that name. */
public record ClientboundSkinPayload(String id, byte[] picture) implements CustomPacketPayload {

    public static final Type<ClientboundSkinPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "skin"));

    public static final StreamCodec<ByteBuf, ClientboundSkinPayload> STREAM_CODEC = StreamCodec.composite(
            MutationProtocolCodecs.ID_CODEC, ClientboundSkinPayload::id,
            ByteBufCodecs.byteArray(SkinPng.MAX_BYTES), ClientboundSkinPayload::picture,
            ClientboundSkinPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
