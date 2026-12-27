package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: a chunk just came with the light of the world, but between these corners the player sees
 * other blocks. Their game works out the light there again, once the light of the world is in its place.
 */
public record ClientboundSiteLightPayload(BlockPos from, BlockPos to) implements CustomPacketPayload {

    public static final Type<ClientboundSiteLightPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "site_light"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ClientboundSiteLightPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ClientboundSiteLightPayload::from,
            BlockPos.STREAM_CODEC, ClientboundSiteLightPayload::to,
            ClientboundSiteLightPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
