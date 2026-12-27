package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import com.storynpcs.compat.net.ByteBufCodecs;
import com.storynpcs.compat.net.StreamCodec;
import com.storynpcs.compat.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: a button in the window of a dungeon.
 *
 * @param dungeon    the id, or {@code random}
 * @param difficulty START and ALONE: the key of the one that was chosen
 */
public record ServerboundDungeonPayload(Action action, String dungeon, String difficulty) implements CustomPacketPayload {

    public enum Action {
        /** Opens the window from the journal. */
        OPEN,
        /** With the party. */
        START,
        ALONE,
        COME,
        STAY,
        RETURN,
        /** The window was closed. */
        CLOSE
    }

    private static final int MAX_ID = 512;

    public static final Type<ServerboundDungeonPayload> TYPE =
            new Type<>(new ResourceLocation(StoryNpcs.MOD_ID, "dungeon_action"));

    public static final StreamCodec<ByteBuf, ServerboundDungeonPayload> STREAM_CODEC =
            ByteBufCodecs.friendly((buffer, payload) -> {
                buffer.writeEnum(payload.action());
                buffer.writeUtf(payload.dungeon(), MAX_ID);
                buffer.writeUtf(payload.difficulty(), MAX_ID);
            }, buffer -> new ServerboundDungeonPayload(buffer.readEnum(Action.class), buffer.readUtf(MAX_ID),
                    buffer.readUtf(MAX_ID)));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
