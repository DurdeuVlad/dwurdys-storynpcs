package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * Answers a {@link ServerboundBlockEditPayload}.
 *
 * @param text   which text of the block editor tells the outcome
 * @param detail a name or reason that the text mentions
 * @param status what the block is doing now, as in {@link ClientboundBlockEditorOpenPayload}
 */
public record ClientboundBlockEditResultPayload(UUID requestId, boolean success, String text, String detail,
                                                String status) implements CustomPacketPayload {

    public static final Type<ClientboundBlockEditResultPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "block_edit_result"));

    public static final StreamCodec<ByteBuf, ClientboundBlockEditResultPayload> STREAM_CODEC =
            MutationProtocolCodecs.versioned(StreamCodec.composite(
                    MutationProtocolCodecs.UUID_CODEC, ClientboundBlockEditResultPayload::requestId,
                    ByteBufCodecs.BOOL, ClientboundBlockEditResultPayload::success,
                    MutationProtocolCodecs.ID_CODEC, ClientboundBlockEditResultPayload::text,
                    MutationProtocolCodecs.MESSAGE_CODEC, ClientboundBlockEditResultPayload::detail,
                    MutationProtocolCodecs.ID_CODEC, ClientboundBlockEditResultPayload::status,
                    ClientboundBlockEditResultPayload::new));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
