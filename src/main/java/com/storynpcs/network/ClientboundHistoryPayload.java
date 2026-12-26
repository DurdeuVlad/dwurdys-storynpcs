package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** The versions of one file, the newest first. */
public record ClientboundHistoryPayload(String file, Component name, Component kind, List<Row> versions)
        implements CustomPacketPayload {

    private static final int MAX_ROWS = 100;

    /**
     * @param at        when, in milliseconds since 1970: every player reads it in their own time zone
     * @param happened  what happened and who did it
     * @param isVersion false where the file was deleted, which is nothing to go back to
     */
    public record Row(int number, long at, Component happened, boolean isVersion) {
        static final StreamCodec<ByteBuf, Row> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Row::number,
                ByteBufCodecs.VAR_LONG, Row::at,
                ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC, Row::happened,
                ByteBufCodecs.BOOL, Row::isVersion,
                Row::new);
    }

    public ClientboundHistoryPayload { versions = versions.stream().limit(MAX_ROWS).toList(); }

    public static final Type<ClientboundHistoryPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "history"));

    public static final StreamCodec<ByteBuf, ClientboundHistoryPayload> STREAM_CODEC =
            MutationProtocolCodecs.editorPayload(StreamCodec.composite(
                    MutationProtocolCodecs.ID_CODEC, ClientboundHistoryPayload::file,
                    ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC, ClientboundHistoryPayload::name,
                    ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC, ClientboundHistoryPayload::kind,
                    Row.CODEC.apply(ByteBufCodecs.list(MAX_ROWS)), ClientboundHistoryPayload::versions,
                    ClientboundHistoryPayload::new));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
