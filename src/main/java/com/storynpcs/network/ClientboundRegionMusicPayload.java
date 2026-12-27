package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import com.storynpcs.compat.net.ByteBufCodecs;
import com.storynpcs.compat.net.StreamCodec;
import com.storynpcs.compat.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: the music of the region the player is in; blank for none. */
public record ClientboundRegionMusicPayload(String sound) implements CustomPacketPayload {

    public static final Type<ClientboundRegionMusicPayload> TYPE =
            new Type<>(new ResourceLocation(StoryNpcs.MOD_ID, "region_music"));

    public static final StreamCodec<ByteBuf, ClientboundRegionMusicPayload> STREAM_CODEC =
            ByteBufCodecs.STRING_UTF8.map(ClientboundRegionMusicPayload::new, ClientboundRegionMusicPayload::sound);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
