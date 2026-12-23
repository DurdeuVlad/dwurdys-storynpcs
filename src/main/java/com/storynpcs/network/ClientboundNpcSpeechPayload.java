package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: an NPC says a short line, shown in a bubble over its head. */
public record ClientboundNpcSpeechPayload(int entityId, String text, int ticks) implements CustomPacketPayload {

    /** Longest line after the player's and NPC's names are filled in. */
    public static final int MAX_TEXT = 1024;

    public static final Type<ClientboundNpcSpeechPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "npc_speech"));

    public static final StreamCodec<ByteBuf, ClientboundNpcSpeechPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ClientboundNpcSpeechPayload::entityId,
            ByteBufCodecs.stringUtf8(MAX_TEXT), ClientboundNpcSpeechPayload::text,
            ByteBufCodecs.VAR_INT, ClientboundNpcSpeechPayload::ticks,
            ClientboundNpcSpeechPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
