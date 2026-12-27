package com.storynpcs.network;

import io.netty.buffer.ByteBuf;
import com.storynpcs.StoryNpcs;
import net.minecraft.network.FriendlyByteBuf;
import com.storynpcs.compat.net.StreamCodec;
import com.storynpcs.compat.net.CustomPacketPayload;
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
            new Type<>(new ResourceLocation(StoryNpcs.MOD_ID, "region_name"));

    public static final StreamCodec<ByteBuf, ClientboundRegionNamePayload> STREAM_CODEC =
            StreamCodec.of((raw, payload) -> {
                var buffer = new FriendlyByteBuf(raw);
                buffer.writeUtf(payload.name);
                buffer.writeUtf(payload.subtitle);
                buffer.writeInt(payload.color);
                buffer.writeVarInt(payload.minLevel);
                buffer.writeVarInt(payload.maxLevel);
                buffer.writeBoolean(payload.found);
                buffer.writeVarInt(payload.foundXp);
            }, raw -> {
                var buffer = new FriendlyByteBuf(raw);
                return new ClientboundRegionNamePayload(buffer.readUtf(), buffer.readUtf(), buffer.readInt(),
                    buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean(), buffer.readVarInt());
            });

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
