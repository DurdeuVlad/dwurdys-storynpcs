package com.storynpcs.domain.role.smith;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.ItemKind;

/** So many of an item. */
public record UpgradeCost(@JsonProperty(value = "item", required = true) ItemKind item,
                          @JsonProperty("count") int count) {

    public static final int MAX_COUNT = ItemKind.MOST_COINS;

    public UpgradeCost {
        if (item == null) throw new IllegalArgumentException("item is required");
        if (count == 0) count = 1; // left out in the file
        if (count < 1 || count > MAX_COUNT) throw new IllegalArgumentException("count must be 1 to " + MAX_COUNT);
    }

    /** Both amounts together, as far as an amount can go. */
    public static int sum(int one, int other) { return (int) Math.min(MAX_COUNT, (long) one + other); }

    public static UpgradeCost of(String item, int count) { return new UpgradeCost(ItemKind.of(item), count); }
}
