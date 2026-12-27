package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import com.storynpcs.compat.net.ByteBufCodecs;
import com.storynpcs.compat.net.StreamCodec;
import com.storynpcs.compat.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** Client to server: the reward that the player picked, by its place in the list. */
public record ServerboundPickRewardPayload(UUID choice, int index) implements CustomPacketPayload {

    public static final Type<ServerboundPickRewardPayload> TYPE =
            new Type<>(new ResourceLocation(StoryNpcs.MOD_ID, "pick_reward"));

    public static final StreamCodec<ByteBuf, ServerboundPickRewardPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.UUID, ServerboundPickRewardPayload::choice,
                    ByteBufCodecs.VAR_INT, ServerboundPickRewardPayload::index,
                    ServerboundPickRewardPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
