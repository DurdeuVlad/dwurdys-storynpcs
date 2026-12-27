package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.runtime.auction.AuctionView;
import io.netty.buffer.ByteBuf;
import com.storynpcs.compat.net.ByteBufCodecs;
import com.storynpcs.compat.net.StreamCodec;
import com.storynpcs.compat.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Server to client: what is on sale at an auctioneer.
 *
 * @param rules   opens the window; without them the payload brings an open one up to date
 * @param entries what is new or changed
 * @param gone    what is not there any more
 */
public record ClientboundAuctionPayload(Optional<AuctionView.Rules> rules, List<AuctionView.Entry> entries, List<UUID> gone)
        implements CustomPacketPayload {

    private static final int MAX_GONE = 512;

    public static final Type<ClientboundAuctionPayload> TYPE =
            new Type<>(new ResourceLocation(StoryNpcs.MOD_ID, "auction"));

    public static final StreamCodec<ByteBuf, ClientboundAuctionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(AuctionView.RULES), ClientboundAuctionPayload::rules,
            AuctionView.ENTRIES, ClientboundAuctionPayload::entries,
            ByteBufCodecs.UUID.apply(ByteBufCodecs.list(MAX_GONE)), ClientboundAuctionPayload::gone,
            ClientboundAuctionPayload::new);

    @Override
    public Type<ClientboundAuctionPayload> type() { return TYPE; }
}
