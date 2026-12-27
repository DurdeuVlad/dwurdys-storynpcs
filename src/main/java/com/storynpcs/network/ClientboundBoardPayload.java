package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.runtime.board.BoardView;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: a quest board.
 *
 * @param opens whether it opens the window; otherwise it only brings an open one up to date
 */
public record ClientboundBoardPayload(BoardView view, boolean opens) implements CustomPacketPayload {

    public static final Type<ClientboundBoardPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "quest_board"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ClientboundBoardPayload> STREAM_CODEC =
            StreamCodec.composite(BoardView.STREAM_CODEC, ClientboundBoardPayload::view,
                    ByteBufCodecs.BOOL, ClientboundBoardPayload::opens, ClientboundBoardPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
