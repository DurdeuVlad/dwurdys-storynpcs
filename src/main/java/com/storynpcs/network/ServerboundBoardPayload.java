package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: a button on the quest board that is open.
 *
 * @param task the id of the task it is about; blank for the chest and for a fresh look
 */
public record ServerboundBoardPayload(Action action, String board, String task) implements CustomPacketPayload {

    public enum Action { REFRESH, BEGIN, SWAP, GIVE_UP, SHARE, OPEN_CHEST }

    private static final int MAX_ID = 512;

    public static final Type<ServerboundBoardPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "quest_board_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ServerboundBoardPayload> STREAM_CODEC =
            StreamCodec.of((buffer, payload) -> {
                buffer.writeEnum(payload.action());
                buffer.writeUtf(payload.board(), MAX_ID);
                buffer.writeUtf(payload.task(), MAX_ID);
            }, buffer -> new ServerboundBoardPayload(buffer.readEnum(Action.class), buffer.readUtf(MAX_ID),
                    buffer.readUtf(MAX_ID)));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
