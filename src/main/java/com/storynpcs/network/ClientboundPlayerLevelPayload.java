package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: the level of this player; 0 in a world without levels. */
public record ClientboundPlayerLevelPayload(int level) implements CustomPacketPayload {

    public static final Type<ClientboundPlayerLevelPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "player_level"));

    public static final StreamCodec<ByteBuf, ClientboundPlayerLevelPayload> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(ClientboundPlayerLevelPayload::new, ClientboundPlayerLevelPayload::level);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
