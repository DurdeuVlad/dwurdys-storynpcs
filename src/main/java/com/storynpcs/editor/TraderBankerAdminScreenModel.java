package com.storynpcs.editor;

import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.role.banker.BankerRole;
import com.storynpcs.domain.role.trader.TradeListing;
import com.storynpcs.domain.role.trader.TraderRole;

import java.util.List;

/**
 * Pure client-side state for the admin trader/banker configuration editor (issue #44).
 * Mirrors {@link NpcRulesScreenModel}'s shape: it mutates a detached {@link NpcDefinition}
 * in place and saves through the existing whole-definition
 * ServerboundNpcSavePayload -&gt; saveNpc path, so server-side validation is identical
 * to every other admin editor and no new network payload is required.
 *
 * <p>Trader and banker are edited on this NPC's existing {@link TraderRole}/{@link BankerRole};
 * if the NPC has neither role configured yet, opening the corresponding tab creates one
 * in memory (not saved until the admin explicitly saves).
 */
public final class TraderBankerAdminScreenModel {

    /**
     * Mirrors {@link BankerRole#MIN_TABS}/{@link BankerRole#MAX_TABS} (issue #76:
     * "tab count cannot exceed six") rather than duplicating a bound of its own —
     * an earlier version of this screen authored an independent MAX_TABS=20 with
     * no reference to the actual target spec; that has been corrected to defer
     * to the domain-level bound so the two can never drift apart again.
     */
    public static final int MIN_TABS = BankerRole.MIN_TABS;
    public static final int MAX_TABS = BankerRole.MAX_TABS;

    public enum Tab { TRADER, BANKER }

    private final NpcDefinition npc;
    private Tab tab = Tab.TRADER;
    // Banker fields (free text, validated on commit)
    private String bankName;
    private String maxTabs;
    private String tabUpgradeCost;
    private String tabUpgradeItem;

    private String statusMessage = "";
    private boolean statusError;

    public TraderBankerAdminScreenModel(NpcDefinition npc) {
        this.npc = npc;
        BankerRole banker = npc.getBanker();
        if (banker == null) {
            bankName = "Standard Vault";
            maxTabs = "4";
            tabUpgradeCost = "1000";
            tabUpgradeItem = ItemKind.EMERALD.toString();
        } else {
            // bankName deserializes from YAML — an explicit null/empty entry
            // must not reach EditBox.setValue (NPE) via the form seed.
            bankName = banker.getBankName() == null ? "Standard Vault" : banker.getBankName();
            maxTabs = Integer.toString(banker.getMaxTabs());
            tabUpgradeCost = Integer.toString(banker.getTabUpgradeCost());
            tabUpgradeItem = banker.getTabUpgradeItem().toString();
        }
    }

    public NpcDefinition getNpc() { return npc; }
    public Tab getTab() { return tab; }
    public void setTab(Tab tab) {
        this.tab = tab;
        setStatus("", false);
    }

    public String getStatusMessage() { return statusMessage; }
    public boolean isStatusError() { return statusError; }
    public void setStatus(String message, boolean isError) {
        statusMessage = message != null ? message : "";
        statusError = isError;
    }

    // ── Trader listings ─────────────────────────────────────────────────────

    /** Read-only snapshot of the current trader listings, or an empty list if the NPC has no trader role. */
    public List<TradeListing> getListings() {
        return npc.getTrader() == null ? List.of() : npc.getTrader().getListings();
    }

    /**
     * Puts an offer from the {@link com.storynpcs.editor.npc.OfferForm} into the shop, and makes
     * the NPC a trader if it is none yet.
     *
     * @param index the offer that it replaces, or -1 for a new one
     */
    public void putListing(int index, TradeListing listing) {
        TraderRole trader = npc.getTrader();
        if (trader == null) {
            trader = new TraderRole();
            npc.setTrader(trader);
        }
        if (index < 0) {
            trader.addListing(listing);
        } else {
            trader.removeListing(index);
            trader.addListingAt(index, listing);
        }
    }

    /** Removes the 0-based listing index. Returns an error string or null. */
    public String removeListing(int index) {
        TraderRole trader = npc.getTrader();
        List<TradeListing> listings = getListings();
        if (trader == null || index < 0 || index >= listings.size()) {
            String err = "Listing index " + (index + 1) + " out of range.";
            setStatus(err, true);
            return err;
        }
        trader.removeListing(index);
        return null;
    }

    public String describeListing(TradeListing listing) {
        return describeListing(listing, id -> id);
    }

    /** @param nameOf turns an item id into what the author should read */
    public String describeListing(TradeListing listing, java.util.function.UnaryOperator<String> nameOf) {
        StringBuilder sb = new StringBuilder();
        sb.append(listing.getOfferCount()).append("x ").append(nameOf.apply(listing.getOfferItemId() + listing.getOfferItemData()))
                .append(" for ").append(listing.getPriceCount()).append("x ").append(nameOf.apply(listing.getPriceItemId() + listing.getPriceItemData()));
        if (listing.hasTwoInputs()) {
            sb.append(" + ").append(listing.getSecondaryPriceCount())
                    .append("x ").append(nameOf.apply(listing.getSecondaryPriceItemId() + listing.getSecondaryPriceItemData()));
        }
        if (listing.getMaxUses() > 0) {
            sb.append(" (").append(listing.getMaxUses()).append(" in stock)");
        }
        if (listing.getRequiredFaction() != null) {
            sb.append(" [req ").append(listing.getRequiredFaction())
                    .append(" >= ").append(listing.getRequiredFactionPoints()).append(']');
        }
        return sb.toString();
    }

    // ── Banker config ───────────────────────────────────────────────────────

    public String getBankNameField() { return bankName; }
    public void setBankNameField(String v) { bankName = v; }
    public String getMaxTabsField() { return maxTabs; }
    public void setMaxTabsField(String v) { maxTabs = v; }
    public String getTabUpgradeCostField() { return tabUpgradeCost; }
    public void setTabUpgradeCostField(String v) { tabUpgradeCost = v; }
    public String getTabUpgradeItemField() { return tabUpgradeItem; }
    public void setTabUpgradeItemField(String v) { tabUpgradeItem = v; }

    /**
     * Validates and applies the banker config fields onto this NPC's banker role
     * (creating one if absent). Returns null on success or an error string; on
     * error, no mutation is made.
     */
    public String commitBankerConfig() {
        if (bankName.isBlank()) {
            String err = "Bank name cannot be blank.";
            setStatus(err, true);
            return err;
        }
        ItemKind upgradeItem;
        int maxTabsValue;
        int costValue;
        try {
            maxTabsValue = parseInt(maxTabs, "max tabs", MIN_TABS, MAX_TABS);
            costValue = parseInt(tabUpgradeCost, "tab upgrade cost", 0, 1_000_000);
            upgradeItem = ItemKind.of(tabUpgradeItem);
        } catch (IllegalArgumentException e) {
            setStatus(e.getMessage(), true);
            return e.getMessage();
        }

        BankerRole banker = npc.getBanker();
        if (banker == null) {
            banker = new BankerRole();
            npc.setBanker(banker);
        }
        banker.setBankName(bankName.trim());
        banker.setMaxTabs(maxTabsValue);
        banker.setTabUpgradeCost(costValue);
        banker.setTabUpgradeItem(upgradeItem);
        return null;
    }

    private static int parseInt(String raw, String label, int min, int max) {
        try {
            int v = Integer.parseInt(raw.trim());
            if (v < min || v > max) {
                throw new IllegalArgumentException(label + " must be between " + min + " and " + max + ".");
            }
            return v;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("'" + raw + "' is not a valid whole number for " + label + ".");
        }
    }
}
