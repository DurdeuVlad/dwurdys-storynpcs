package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** Client to server: the reward that the player picked, by its place in the list. */
public record ServerboundPickRewardPayload(UUID choice, int index) implements CustomPacketPayload {

    public static final Type<ServerboundPickRewardPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "pick_reward"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ServerboundPickRewardPayload> STREAM_CODEC =
            StreamCodec.composite(
                    UUIDUtil.STREAM_CODEC, ServerboundPickRewardPayload::choice,
                    ByteBufCodecs.VAR_INT, ServerboundPickRewardPayload::index,
                    ServerboundPickRewardPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
