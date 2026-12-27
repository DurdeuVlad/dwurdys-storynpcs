package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import com.storynpcs.compat.net.ByteBufCodecs;
import com.storynpcs.compat.net.StreamCodec;
import com.storynpcs.compat.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: the music of the boss fight that the player is in; blank when it is over. */
public record ClientboundFightMusicPayload(String sound) implements CustomPacketPayload {

    public static final Type<ClientboundFightMusicPayload> TYPE =
            new Type<>(new ResourceLocation(StoryNpcs.MOD_ID, "fight_music"));

    public static final StreamCodec<ByteBuf, ClientboundFightMusicPayload> STREAM_CODEC =
            ByteBufCodecs.stringUtf8(256).map(ClientboundFightMusicPayload::new, ClientboundFightMusicPayload::sound);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
