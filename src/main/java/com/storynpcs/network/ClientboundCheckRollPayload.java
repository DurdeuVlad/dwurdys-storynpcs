package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.service.CheckRoll;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** The player rolled a skill check. In a conversation it comes right before the line that follows. */
public record ClientboundCheckRollPayload(CheckRoll roll) implements CustomPacketPayload {

    public static final Type<ClientboundCheckRollPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "check_roll"));

    public static final StreamCodec<ByteBuf, ClientboundCheckRollPayload> STREAM_CODEC =
            CheckCodecs.ROLL.map(ClientboundCheckRollPayload::new, ClientboundCheckRollPayload::roll);

    @Override
    public Type<ClientboundCheckRollPayload> type() { return TYPE; }
}
