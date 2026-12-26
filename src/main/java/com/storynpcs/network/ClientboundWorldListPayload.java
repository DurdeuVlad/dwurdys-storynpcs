package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.editor.world.WorldSection;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** One section of the StoryNPCs screen as it is right now. */
public record ClientboundWorldListPayload(WorldSection section, List<Row> rows) implements CustomPacketPayload {

    /** A list this long is searched by typing, not by reading. */
    public static final int MAX_ROWS = 1000;

    /** @param active an NPC that is held still, or a scene that is playing */
    public record Row(String id, Component label, Component detail, boolean active) {
        static final StreamCodec<ByteBuf, Row> CODEC = StreamCodec.composite(
                MutationProtocolCodecs.ID_CODEC, Row::id,
                ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC, Row::label,
                ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC, Row::detail,
                ByteBufCodecs.BOOL, Row::active,
                Row::new);
    }

    public ClientboundWorldListPayload { rows = rows.stream().limit(MAX_ROWS).toList(); }

    public static final Type<ClientboundWorldListPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "world_list"));

    public static final StreamCodec<ByteBuf, ClientboundWorldListPayload> STREAM_CODEC =
            MutationProtocolCodecs.editorPayload(StreamCodec.composite(
                    ServerboundWorldPayload.SECTION_CODEC, ClientboundWorldListPayload::section,
                    Row.CODEC.apply(ByteBufCodecs.list(MAX_ROWS)), ClientboundWorldListPayload::rows,
                    ClientboundWorldListPayload::new));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
