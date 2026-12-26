package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.skin.SkinPng;
import io.netty.buffer.ByteBuf;
import com.storynpcs.compat.net.ByteBufCodecs;
import com.storynpcs.compat.net.StreamCodec;
import com.storynpcs.compat.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: a painted skin as a PNG file, empty when this server has none by that name. */
public record ClientboundSkinPayload(String id, byte[] picture) implements CustomPacketPayload {

    public static final Type<ClientboundSkinPayload> TYPE =
            new Type<>(new ResourceLocation(StoryNpcs.MOD_ID, "skin"));

    public static final StreamCodec<ByteBuf, ClientboundSkinPayload> STREAM_CODEC = StreamCodec.composite(
            MutationProtocolCodecs.ID_CODEC, ClientboundSkinPayload::id,
            ByteBufCodecs.byteArray(SkinPng.MAX_BYTES), ClientboundSkinPayload::picture,
            ClientboundSkinPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
