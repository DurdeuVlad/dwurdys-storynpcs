package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** An operator saves an animation; an empty {@code json} deletes it. */
public record ServerboundAnimationSavePayload(String animationId, String json, long expectedRevision, UUID requestId)
        implements CustomPacketPayload {

    public ServerboundAnimationSavePayload {
        if (expectedRevision < 0) expectedRevision = 0;
    }

    public static final Type<ServerboundAnimationSavePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "animation_save"));

    public static final StreamCodec<ByteBuf, ServerboundAnimationSavePayload> STREAM_CODEC =
            MutationProtocolCodecs.editorPayload(StreamCodec.composite(
                    MutationProtocolCodecs.ID_CODEC, ServerboundAnimationSavePayload::animationId,
                    MutationProtocolCodecs.JSON_CODEC, ServerboundAnimationSavePayload::json,
                    ByteBufCodecs.VAR_LONG, ServerboundAnimationSavePayload::expectedRevision,
                    MutationProtocolCodecs.UUID_CODEC, ServerboundAnimationSavePayload::requestId,
                    ServerboundAnimationSavePayload::new));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
