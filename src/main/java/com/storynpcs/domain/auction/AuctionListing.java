package com.storynpcs.domain.auction;

import com.storynpcs.domain.common.ItemKind;

import java.util.UUID;

/**
 * Something that a player offers to the others, until its owner has what is theirs.
 *
 * @param item       the whole stack, as Minecraft writes it
 * @param itemId     which item it is, to list it without reading the stack
 * @param price      for all of it
 * @param feePercent what the auctioneer keeps of the price, as it was when it was offered
 * @param endsAt     real time in milliseconds, like {@code listedAt}
 * @param buyer      the name of who bought it, or null
 */
public record AuctionListing(UUID id, String market, UUID seller, String sellerName, String item, String itemId, int count,
                             ItemKind priceItem, int price, int feePercent, long listedAt, long endsAt, State state, String buyer) {

    public enum State {
        /** Can be bought. */
        OPEN,
        /** The price waits for the seller. */
        SOLD,
        /** The item waits for the seller. */
        RETURNED
    }

    public AuctionListing {
        if (id == null || seller == null || item == null || itemId == null || priceItem == null || state == null) {
            throw new IllegalArgumentException("an auction without its owner, its item or its price");
        }
        market = market == null ? "main" : market;
        sellerName = sellerName == null ? "" : sellerName;
    }

    /** What the seller gets when it is sold. */
    public int proceeds() { return price - fee(price, feePercent); }

    /** Whole items, in favour of the player. */
    public static int fee(int price, int percent) { return (int) ((long) price * percent / 100); }

    public boolean isOver(long now) { return state == State.OPEN && now >= endsAt; }

    AuctionListing with(State state, String buyer) {
        return new AuctionListing(id, market, seller, sellerName, item, itemId, count, priceItem, price, feePercent,
                listedAt, endsAt, state, buyer);
    }
}
