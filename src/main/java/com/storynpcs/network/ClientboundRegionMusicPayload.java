package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: the music of the region the player is in; blank for none. */
public record ClientboundRegionMusicPayload(String sound) implements CustomPacketPayload {

    public static final Type<ClientboundRegionMusicPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "region_music"));

    public static final StreamCodec<ByteBuf, ClientboundRegionMusicPayload> STREAM_CODEC =
            ByteBufCodecs.STRING_UTF8.map(ClientboundRegionMusicPayload::new, ClientboundRegionMusicPayload::sound);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
