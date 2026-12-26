package com.storynpcs.domain.role.trader;

/**
 * Shared single-line descriptions for trade listings, used by the
 * {@code /storynpcs npc trade list} command output and the client trade screen
 * so both surfaces describe a listing identically.
 */
public final class TradeSummaries {

    private TradeSummaries() {}

    /** e.g. "3x minecraft:bread <- 1x minecraft:emerald (uses: 2/5)" */
    public static String describe(TradeListing listing) {
        StringBuilder sb = new StringBuilder();
        sb.append(Math.max(1, listing.getOfferCount())).append('x').append(' ')
                .append(listing.getOfferItemId())
                .append(" <- ")
                .append(Math.max(1, listing.getPriceCount())).append('x').append(' ')
                .append(listing.getPriceItemId());
        if (listing.hasTwoInputs()) {
            sb.append(" + ").append(listing.getSecondaryPriceCount()).append('x').append(' ')
                    .append(listing.getSecondaryPriceItemId());
        }
        if (listing.getMaxUses() > 0) {
            sb.append(" (uses: ").append(listing.getUses()).append('/').append(listing.getMaxUses()).append(')');
        }
        if (listing.getRequiredFaction() != null) {
            sb.append(" [faction: ").append(listing.getRequiredFaction())
                    .append(" >= ").append(listing.getRequiredFactionPoints()).append(']');
        }
        return sb.toString();
    }

    /**
     * Title of the shop window: "Riverside Market - Eve", or just "Eve" when the shop has no name of
     * its own. Shops made with the wand up to 1.4.1 kept the wand's placeholder as their name.
     */
    public static String title(String marketName, String npcName) {
        String market = marketName == null ? "" : marketName.trim();
        String npc = npcName == null ? "" : npcName.trim();
        if (npc.isEmpty()) return market;
        boolean unnamed = market.isEmpty() || market.equals(npc) || market.equals(new TraderRole().getMarketName())
                || market.matches("StoryNPC \\d+");
        return unnamed ? npc : market + " - " + npc;
    }

    /** Plain-language reason a listing is unavailable, or null when purchasable. */
    public static String unavailableReason(TradeListing listing, int playerFactionScore) {
        if (listing.getMaxUses() > 0 && listing.getUses() >= listing.getMaxUses()) {
            return "Sold out";
        }
        if (listing.getRequiredFaction() != null && playerFactionScore < listing.getRequiredFactionPoints()) {
            return "Needs " + listing.getRequiredFactionPoints() + " points with " + readable(listing.getRequiredFaction().getPath());
        }
        return null;
    }

    /** "town_guard" as "Town guard": players know no ids. */
    private static String readable(String path) {
        String words = path.substring(path.lastIndexOf('/') + 1).replace('_', ' ').trim();
        return words.isEmpty() ? path : Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }
}
