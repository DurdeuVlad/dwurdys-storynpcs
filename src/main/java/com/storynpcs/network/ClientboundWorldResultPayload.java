package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import com.storynpcs.compat.net.ByteBufCodecs;
import com.storynpcs.compat.net.StreamCodec;
import com.storynpcs.compat.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** What came of a {@link ServerboundWorldPayload}. */
public record ClientboundWorldResultPayload(UUID requestId, ServerboundWorldPayload.Action action, boolean success,
                                            Component message, String id, long revision)
        implements CustomPacketPayload {

    public static final Type<ClientboundWorldResultPayload> TYPE =
            new Type<>(new ResourceLocation(StoryNpcs.MOD_ID, "world_result"));

    public static final StreamCodec<ByteBuf, ClientboundWorldResultPayload> STREAM_CODEC =
            MutationProtocolCodecs.editorPayload(StreamCodec.composite(
                    MutationProtocolCodecs.UUID_CODEC, ClientboundWorldResultPayload::requestId,
                    ServerboundWorldPayload.ACTION_CODEC, ClientboundWorldResultPayload::action,
                    ByteBufCodecs.BOOL, ClientboundWorldResultPayload::success,
                    ByteBufCodecs.COMPONENT, ClientboundWorldResultPayload::message,
                    MutationProtocolCodecs.ID_CODEC, ClientboundWorldResultPayload::id,
                    ByteBufCodecs.VAR_LONG, ClientboundWorldResultPayload::revision,
                    ClientboundWorldResultPayload::new));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
