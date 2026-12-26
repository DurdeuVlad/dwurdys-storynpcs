package com.storynpcs.domain.role.trader;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class TraderRole {

    @JsonProperty
    private String marketName = "Trader";

    @JsonProperty
    private List<TradeListing> listings = new ArrayList<>();

    @JsonProperty
    private int restockIntervalTicks = 24000; // 1 in-game day default

    /**
     * The NPC whose shop this one is a second counter of: same offers, one stock.
     * Its own offers are kept but not sold while this is set.
     */
    @JsonProperty
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private NamespacedId sameShopAs;

    public TraderRole() {}

    public TraderRole(String marketName) {
        this.marketName = marketName != null ? marketName : "Trader";
    }

    public String getMarketName() { return marketName; }
    public void setMarketName(String marketName) { this.marketName = marketName; }

    public NamespacedId getSameShopAs() { return sameShopAs; }
    public void setSameShopAs(NamespacedId sameShopAs) { this.sameShopAs = sameShopAs; }

    public List<TradeListing> getListings() { return Collections.unmodifiableList(listings); }
    public void setListings(List<TradeListing> listings) {
        this.listings = listings != null ? new ArrayList<>(listings) : new ArrayList<>();
        for (TradeListing listing : this.listings) {
            if (listing != null) listing.ensureStableId();
        }
    }

    public void addListing(TradeListing listing) {
        if (listing != null) {
            listing.ensureStableId();
            this.listings.add(listing);
        }
    }

    /** Removes and returns the listing at the given index, or null when out of range. */
    public TradeListing removeListing(int index) {
        if (index < 0 || index >= listings.size()) {
            return null;
        }
        return listings.remove(index);
    }

    /** Re-inserts a previously removed listing at the given index (rollback helper). */
    public void addListingAt(int index, TradeListing listing) {
        if (listing != null && index >= 0 && index <= listings.size()) {
            this.listings.add(index, listing);
        }
    }

    /**
     * Role-wide restock interval used when a listing does not set its own —
     * the target's daily-reset default (24000 ticks). A listing's explicit
     * {@code restockIntervalTicks} always wins; 0 here + 0 on the listing
     * means permanent stock.
     */
    public int getRestockIntervalTicks() { return restockIntervalTicks; }
    public void setRestockIntervalTicks(int restockIntervalTicks) {
        if (restockIntervalTicks < 0) {
            throw new IllegalArgumentException("restockIntervalTicks must be >= 0");
        }
        this.restockIntervalTicks = restockIntervalTicks;
    }

    /** The interval a listing actually restocks on: its own when set, else the role default. */
    public long effectiveRestockInterval(TradeListing listing) {
        if (listing != null && listing.getRestockIntervalTicks() > 0) {
            return listing.getRestockIntervalTicks();
        }
        return restockIntervalTicks;
    }
}
