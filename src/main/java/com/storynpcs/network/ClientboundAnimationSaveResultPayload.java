package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import com.storynpcs.compat.net.ByteBufCodecs;
import com.storynpcs.compat.net.StreamCodec;
import com.storynpcs.compat.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** What became of a {@link ServerboundAnimationSavePayload}. */
public record ClientboundAnimationSaveResultPayload(boolean success, String message, UUID requestId, long revision)
        implements CustomPacketPayload {

    public static final Type<ClientboundAnimationSaveResultPayload> TYPE =
            new Type<>(new ResourceLocation(StoryNpcs.MOD_ID, "animation_save_result"));

    public static final StreamCodec<ByteBuf, ClientboundAnimationSaveResultPayload> STREAM_CODEC =
            MutationProtocolCodecs.versioned(StreamCodec.composite(
                    ByteBufCodecs.BOOL, ClientboundAnimationSaveResultPayload::success,
                    MutationProtocolCodecs.MESSAGE_CODEC, ClientboundAnimationSaveResultPayload::message,
                    MutationProtocolCodecs.UUID_CODEC, ClientboundAnimationSaveResultPayload::requestId,
                    ByteBufCodecs.VAR_LONG, ClientboundAnimationSaveResultPayload::revision,
                    ClientboundAnimationSaveResultPayload::new));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
