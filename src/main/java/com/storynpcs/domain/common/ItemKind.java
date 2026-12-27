package com.storynpcs.domain.common;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * An item without an amount, such as what a fee is paid in. Written as one text
 * like in {@code /give}: the id, directly followed by its data (name, enchantments)
 * when only the item with exactly that data counts. The data has the format of
 * {@link com.storynpcs.domain.npc.NpcItemStack#components()}.
 */
public record ItemKind(NamespacedId itemId, String data) {

    public static final ItemKind EMERALD = new ItemKind(NamespacedId.of("minecraft", "emerald"), "");
    /** Coins, which players also have in a wallet; see {@code com.storynpcs.item.Coins}. */
    public static final ItemKind COIN = new ItemKind(NamespacedId.of("storynpcs", "coin"), "");
    /** The most of anything that a price, a drop or a reward can name in coins. */
    public static final int MOST_COINS = 1_000_000_000;
    private static final int MAX_DATA_LENGTH = 4096;
    /** Of the whole text. */
    public static final int MAX_LENGTH = MAX_DATA_LENGTH + 256;

    public ItemKind {
        if (itemId == null) throw new IllegalArgumentException("item id is required");
        data = data == null ? "" : data.trim();
        if (!data.isEmpty() && !data.startsWith("{")) {
            throw new IllegalArgumentException("item data must be in { }");
        }
        if (data.length() > MAX_DATA_LENGTH) {
            throw new IllegalArgumentException("item data exceeds " + MAX_DATA_LENGTH + " characters");
        }
    }

    /** Ids without a namespace are Minecraft's, as everywhere else in the game. */
    @JsonCreator
    public static ItemKind of(String text) {
        if (text == null || text.isBlank()) throw new IllegalArgumentException("item id is required");
        int brace = text.indexOf('{');
        String id = (brace < 0 ? text : text.substring(0, brace)).trim();
        return new ItemKind(NamespacedId.of(id.contains(":") ? id : "minecraft:" + id),
                brace < 0 ? "" : text.substring(brace));
    }

    /** {@code kind}, or emeralds when there is none. */
    public static ItemKind orEmerald(ItemKind kind) { return kind == null ? EMERALD : kind; }

    public boolean isCoins() { return equals(COIN); }

    /** Whether an item id as written in a file means coins. */
    public static boolean isCoins(String itemId) {
        return itemId != null && itemId.trim().equals(COIN.itemId().toString());
    }

    @Override
    @JsonValue
    public String toString() { return itemId + data; }
}
