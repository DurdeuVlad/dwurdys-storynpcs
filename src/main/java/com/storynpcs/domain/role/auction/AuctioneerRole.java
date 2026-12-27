package com.storynpcs.domain.role.auction;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.auction.ItemFilter;
import com.storynpcs.domain.common.ItemKind;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** An NPC where players sell things to each other. */
public class AuctioneerRole {

    public static final String MAIN_MARKET = "main";
    public static final int MAX_MARKET = 32;
    public static final int MAX_ACCEPTS = 64;
    /** The fee is what the settings of the server say. */
    public static final int SERVER_FEE = -1;
    private static final Pattern MARKET = Pattern.compile("[a-z0-9_.-]{1," + MAX_MARKET + "}");

    /** Auctioneers with the same market sell the same things. */
    @JsonProperty
    private String market = MAIN_MARKET;

    /** What things cost here. */
    @JsonProperty
    private ItemKind priceItem = ItemKind.COIN;

    /** What the auctioneer keeps when something is sold, in percent of the price. */
    @JsonProperty
    @JsonInclude(value = JsonInclude.Include.CUSTOM, valueFilter = FromTheServer.class)
    private int saleFeePercent = SERVER_FEE;

    /** What it costs to offer something, in percent of the price. Nobody gets it back. */
    @JsonProperty
    @JsonInclude(value = JsonInclude.Include.CUSTOM, valueFilter = FromTheServer.class)
    private int listingFeePercent = SERVER_FEE;

    /** The only things that can be sold here, see {@link ItemFilter}; everything when empty. */
    @JsonProperty
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private List<String> accepts = new ArrayList<>();

    public String getMarket() { return market; }

    public void setMarket(String market) {
        if (market == null || market.isBlank()) {
            this.market = MAIN_MARKET;
            return;
        }
        if (!isMarket(market)) {
            throw new IllegalArgumentException("a market is 1 to " + MAX_MARKET + " small letters, digits, _ . or -");
        }
        this.market = market;
    }

    public static boolean isMarket(String market) { return MARKET.matcher(market).matches(); }

    public ItemKind getPriceItem() { return priceItem; }
    public void setPriceItem(ItemKind priceItem) { this.priceItem = priceItem == null ? ItemKind.COIN : priceItem; }

    public int getSaleFeePercent() { return saleFeePercent; }
    public void setSaleFeePercent(int percent) { saleFeePercent = percent("saleFeePercent", percent); }

    public int getListingFeePercent() { return listingFeePercent; }
    public void setListingFeePercent(int percent) { listingFeePercent = percent("listingFeePercent", percent); }

    private static int percent(String name, int percent) {
        if (percent < SERVER_FEE || percent > 100) {
            throw new IllegalArgumentException(name + " must be from 0 to 100, or -1 for the setting of the server");
        }
        return percent;
    }

    public List<String> getAccepts() { return accepts; }

    public void setAccepts(List<String> accepts) {
        List<String> entries = accepts == null ? List.of() : accepts;
        if (entries.size() > MAX_ACCEPTS) throw new IllegalArgumentException("accepts has at most " + MAX_ACCEPTS + " entries");
        for (String entry : entries) {
            if (!ItemFilter.isEntry(entry)) {
                throw new IllegalArgumentException("accepts takes item ids, #tags and modid:*, not '" + entry + "'");
            }
        }
        this.accepts = new ArrayList<>(entries);
    }

    /** Leaves a fee out of the file when it is the one of the server. */
    static final class FromTheServer {
        @Override
        public boolean equals(Object value) { return value instanceof Integer fee && fee == SERVER_FEE; }

        @Override
        public int hashCode() { return SERVER_FEE; }
    }
}
