package com.storynpcs.domain.board;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.ItemKind;

import java.util.Objects;

/** What it costs to get another task instead of one that a player does not like. */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class BoardSwap {

    public static final int MAX_SWAPS = 100;
    public static final int MAX_PRICE = 6_400;

    /** How often a player can swap until new tasks come; 0 is never. */
    @JsonProperty
    private int most = 3;

    /** How many of them cost nothing. */
    @JsonProperty
    private int free = 1;

    /** What the others are paid in; none is an emerald. */
    @JsonProperty
    private ItemKind priceItem;

    @JsonProperty
    private int price = 1;

    /** How much more each further swap costs. */
    @JsonProperty
    private int rise = 1;

    /** What the next swap costs a player who swapped {@code done} times already. */
    public int priceAfter(int done) {
        return done < free ? 0 : Math.min(MAX_PRICE, price + (done - free) * rise);
    }

    public int getMost() { return most; }
    public void setMost(int most) { this.most = clamp(most, 0, MAX_SWAPS); }

    public int getFree() { return free; }
    public void setFree(int free) { this.free = clamp(free, 0, MAX_SWAPS); }

    public ItemKind getPriceItem() { return priceItem; }
    public void setPriceItem(ItemKind priceItem) { this.priceItem = priceItem; }

    public int getPrice() { return price; }
    public void setPrice(int price) { this.price = clamp(price, 0, MAX_PRICE); }

    public int getRise() { return rise; }
    public void setRise(int rise) { this.rise = clamp(rise, 0, MAX_PRICE); }

    /** Lets files leave out a swap that is as usual. */
    @Override
    public boolean equals(Object other) {
        return other instanceof BoardSwap swap && most == swap.most && free == swap.free && price == swap.price
                && rise == swap.rise && Objects.equals(priceItem, swap.priceItem);
    }

    @Override
    public int hashCode() { return Objects.hash(most, free, priceItem, price, rise); }

    private static int clamp(int value, int least, int most) { return Math.max(least, Math.min(most, value)); }
}
