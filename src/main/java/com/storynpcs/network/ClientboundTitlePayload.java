package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * Server → client: the title above the name of a player in sight.
 *
 * @param text empty for none
 */
public record ClientboundTitlePayload(UUID player, String text, int color) implements CustomPacketPayload {

    public static final Type<ClientboundTitlePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "player_title"));

    public static final StreamCodec<FriendlyByteBuf, ClientboundTitlePayload> STREAM_CODEC =
            StreamCodec.of((buffer, payload) -> {
                buffer.writeUUID(payload.player);
                buffer.writeUtf(payload.text);
                buffer.writeInt(payload.color);
            }, buffer -> new ClientboundTitlePayload(buffer.readUUID(), buffer.readUtf(), buffer.readInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
