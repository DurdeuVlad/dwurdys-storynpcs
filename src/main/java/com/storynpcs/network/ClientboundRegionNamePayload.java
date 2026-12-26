package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: the player came into a region.
 *
 * @param minLevel 0 when the region has no levels
 * @param found    whether the player is there for the first time
 */
public record ClientboundRegionNamePayload(String name, String subtitle, int color, int minLevel, int maxLevel,
                                           boolean found, int foundXp) implements CustomPacketPayload {

    public static final Type<ClientboundRegionNamePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "region_name"));

    public static final StreamCodec<FriendlyByteBuf, ClientboundRegionNamePayload> STREAM_CODEC =
            StreamCodec.of((buffer, payload) -> {
                buffer.writeUtf(payload.name);
                buffer.writeUtf(payload.subtitle);
                buffer.writeInt(payload.color);
                buffer.writeVarInt(payload.minLevel);
                buffer.writeVarInt(payload.maxLevel);
                buffer.writeBoolean(payload.found);
                buffer.writeVarInt(payload.foundXp);
            }, buffer -> new ClientboundRegionNamePayload(buffer.readUtf(), buffer.readUtf(), buffer.readInt(),
                    buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean(), buffer.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
