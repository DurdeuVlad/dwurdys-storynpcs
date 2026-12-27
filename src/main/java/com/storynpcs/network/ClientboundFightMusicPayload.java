package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: the music of the boss fight or the world event that the player is in; blank when it is over.
 * @param event whether it is that of an event, which goes on after a boss in it is beaten
 */
public record ClientboundFightMusicPayload(String sound, boolean event) implements CustomPacketPayload {

    public static final Type<ClientboundFightMusicPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "fight_music"));

    public static final StreamCodec<ByteBuf, ClientboundFightMusicPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.stringUtf8(256), ClientboundFightMusicPayload::sound,
                    ByteBufCodecs.BOOL, ClientboundFightMusicPayload::event,
                    ClientboundFightMusicPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
