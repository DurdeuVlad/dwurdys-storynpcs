package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.block.BlockKind;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Opens the settings of a placed block on an operator's client.
 *
 * @param json    the settings, see {@link BlockKind}
 * @param status  what the block is doing, as the text of the block editor for it; blank for nothing to tell
 */
public record ClientboundBlockEditorOpenPayload(BlockPos pos, BlockKind kind, String json, String catalogJson,
                                                String status) implements CustomPacketPayload {

    public static final Type<ClientboundBlockEditorOpenPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "block_editor_open"));

    public static final StreamCodec<ByteBuf, ClientboundBlockEditorOpenPayload> STREAM_CODEC =
            MutationProtocolCodecs.editorPayload(StreamCodec.composite(
                    BlockPos.STREAM_CODEC, ClientboundBlockEditorOpenPayload::pos,
                    MutationProtocolCodecs.BLOCK_KIND_CODEC, ClientboundBlockEditorOpenPayload::kind,
                    MutationProtocolCodecs.JSON_CODEC, ClientboundBlockEditorOpenPayload::json,
                    MutationProtocolCodecs.JSON_CODEC, ClientboundBlockEditorOpenPayload::catalogJson,
                    MutationProtocolCodecs.ID_CODEC, ClientboundBlockEditorOpenPayload::status,
                    ClientboundBlockEditorOpenPayload::new));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
