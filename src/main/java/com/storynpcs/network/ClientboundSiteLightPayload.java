package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import net.minecraft.core.BlockPos;
import io.netty.buffer.ByteBuf;
import com.storynpcs.compat.net.ByteBufCodecs;
import com.storynpcs.compat.net.StreamCodec;
import com.storynpcs.compat.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: a chunk just came with the light of the world, but between these corners the player sees
 * other blocks. Their game works out the light there again, once the light of the world is in its place.
 */
public record ClientboundSiteLightPayload(BlockPos from, BlockPos to) implements CustomPacketPayload {

    public static final Type<ClientboundSiteLightPayload> TYPE =
            new Type<>(new ResourceLocation(StoryNpcs.MOD_ID, "site_light"));

    public static final StreamCodec<ByteBuf, ClientboundSiteLightPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BLOCK_POS, ClientboundSiteLightPayload::from,
            ByteBufCodecs.BLOCK_POS, ClientboundSiteLightPayload::to,
            ClientboundSiteLightPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
