package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: the music of the boss fight that the player is in; blank when it is over. */
public record ClientboundFightMusicPayload(String sound) implements CustomPacketPayload {

    public static final Type<ClientboundFightMusicPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "fight_music"));

    public static final StreamCodec<ByteBuf, ClientboundFightMusicPayload> STREAM_CODEC =
            ByteBufCodecs.stringUtf8(256).map(ClientboundFightMusicPayload::new, ClientboundFightMusicPayload::sound);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
