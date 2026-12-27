package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * Client to server: a button at the auctioneer that is open.
 *
 * @param id     what it is about; no meaning for SELL, COLLECT_ALL and CLOSE
 * @param item   for SELL: the id of the item that the player saw in the slot
 * @param slot   for SELL: where it is in the inventory
 * @param count  for SELL: how many of it
 * @param price  for SELL: for all of them together
 * @param hours  for SELL: how long
 */
public record ServerboundAuctionPayload(Action action, UUID id, String item, int slot, int count, int price, int hours)
        implements CustomPacketPayload {

    public enum Action { BUY, SELL, CANCEL, COLLECT, COLLECT_ALL, CLOSE }

    private static final UUID NOTHING = new UUID(0, 0);
    private static final int MAX_ID = 256;

    public static ServerboundAuctionPayload of(Action action, UUID id) {
        return new ServerboundAuctionPayload(action, id == null ? NOTHING : id, "", 0, 0, 0, 0);
    }

    public static ServerboundAuctionPayload sell(String item, int slot, int count, int price, int hours) {
        return new ServerboundAuctionPayload(Action.SELL, NOTHING, item, slot, count, price, hours);
    }

    public static final Type<ServerboundAuctionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "auction_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ServerboundAuctionPayload> STREAM_CODEC =
            StreamCodec.of((buffer, payload) -> {
                buffer.writeEnum(payload.action());
                UUIDUtil.STREAM_CODEC.encode(buffer, payload.id());
                buffer.writeUtf(payload.item(), MAX_ID);
                buffer.writeVarInt(payload.slot());
                buffer.writeVarInt(payload.count());
                buffer.writeVarInt(payload.price());
                buffer.writeVarInt(payload.hours());
            }, buffer -> new ServerboundAuctionPayload(buffer.readEnum(Action.class), UUIDUtil.STREAM_CODEC.decode(buffer),
                    buffer.readUtf(MAX_ID), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt()));

    @Override
    public Type<ServerboundAuctionPayload> type() { return TYPE; }
}
