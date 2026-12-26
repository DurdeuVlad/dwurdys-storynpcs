package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** What came of a {@link ServerboundWorldPayload}. */
public record ClientboundWorldResultPayload(UUID requestId, ServerboundWorldPayload.Action action, boolean success,
                                            Component message, String id, long revision)
        implements CustomPacketPayload {

    public static final Type<ClientboundWorldResultPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "world_result"));

    public static final StreamCodec<ByteBuf, ClientboundWorldResultPayload> STREAM_CODEC =
            MutationProtocolCodecs.editorPayload(StreamCodec.composite(
                    MutationProtocolCodecs.UUID_CODEC, ClientboundWorldResultPayload::requestId,
                    ServerboundWorldPayload.ACTION_CODEC, ClientboundWorldResultPayload::action,
                    ByteBufCodecs.BOOL, ClientboundWorldResultPayload::success,
                    ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC, ClientboundWorldResultPayload::message,
                    MutationProtocolCodecs.ID_CODEC, ClientboundWorldResultPayload::id,
                    ByteBufCodecs.VAR_LONG, ClientboundWorldResultPayload::revision,
                    ClientboundWorldResultPayload::new));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
