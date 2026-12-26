package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.service.BlockEditService;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** An author's new settings for a placed block, and what to do with it after. */
public record ServerboundBlockEditPayload(BlockPos pos, BlockKind kind, BlockEditService.Action action, String json,
                                          UUID requestId) implements CustomPacketPayload {

    private static final StreamCodec<ByteBuf, BlockEditService.Action> ACTION_CODEC =
            MutationProtocolCodecs.enumCodec(BlockEditService.Action.class);

    public static final Type<ServerboundBlockEditPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "block_edit"));

    public static final StreamCodec<ByteBuf, ServerboundBlockEditPayload> STREAM_CODEC =
            MutationProtocolCodecs.versioned(StreamCodec.composite(
                    BlockPos.STREAM_CODEC, ServerboundBlockEditPayload::pos,
                    MutationProtocolCodecs.BLOCK_KIND_CODEC, ServerboundBlockEditPayload::kind,
                    ACTION_CODEC, ServerboundBlockEditPayload::action,
                    MutationProtocolCodecs.JSON_CODEC, ServerboundBlockEditPayload::json,
                    MutationProtocolCodecs.UUID_CODEC, ServerboundBlockEditPayload::requestId,
                    ServerboundBlockEditPayload::new));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
