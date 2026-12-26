package com.storynpcs.lite;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.role.trader.TradeListing;
import com.storynpcs.persistence.TradeStateRepository;
import com.storynpcs.yaml.DefinitionRegistry;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Shops: which offers a player sees and how many are left. The stock is one for all players. */
public final class LiteShops {
    private final DefinitionRegistry registry;
    private final LiteQuests quests;
    private final TradeStateRepository stock;

    public LiteShops(DefinitionRegistry registry, LiteQuests quests, TradeStateRepository stock) {
        this.registry = registry;
        this.quests = quests;
        this.stock = stock;
    }

    /** An offer with what was sold of it since the last restock. */
    public record Offer(String shopId, TradeListing listing, int sold) {
        public boolean soldOut() {
            return listing.getMaxUses() > 0 && sold >= listing.getMaxUses();
        }
    }

    /** The NPC whose shop this is, following sameShopAs. Null without a shop, or when the shared one is gone. */
    private NpcDefinition owner(NpcDefinition npc) {
        Set<NamespacedId> seen = new HashSet<>();
        for (NpcDefinition at = npc; at != null && at.getTrader() != null && seen.add(at.getId()); ) {
            NamespacedId shared = at.getTrader().getSameShopAs();
            if (shared == null) return at;
            at = registry.getNpc(shared).orElse(null);
        }
        return null;
    }

    public boolean hasShop(NpcDefinition npc) {
        NpcDefinition owner = owner(npc);
        return owner != null && owner.getTrader().getListings().stream().anyMatch(LiteShops::supported);
    }

    /** Offers whose items carry a name, enchantments or other data are written in the mod's own format. */
    static boolean supported(TradeListing listing) {
        return listing.getOfferItemData().isBlank() && listing.getPriceItemData().isBlank()
                && listing.getSecondaryPriceItemData().isBlank();
    }

    /** The offers this player may buy, sold out ones included. */
    public List<Offer> offers(QuestPlayer player, NpcDefinition npc, long gameTime) throws IOException {
        NpcDefinition owner = owner(npc);
        List<Offer> out = new ArrayList<>();
        if (owner == null) return out;
        for (TradeListing listing : owner.getTrader().getListings()) {
            if (!supported(listing) || !reputationIsEnough(player, listing)) continue;
            out.add(offer(owner, listing, gameTime));
        }
        return out;
    }

    /** Books one sale before the items change hands. False when it is sold out by now. */
    public boolean sell(QuestPlayer player, Offer seen, long gameTime) throws IOException {
        NpcDefinition owner = registry.getNpc(NamespacedId.of(seen.shopId())).orElse(null);
        // After a reload an open window still holds the old offer, perhaps at an old price.
        if (owner == null || owner.getTrader() == null || owner.getTrader().getListings().stream()
                .noneMatch(l -> l == seen.listing()) || !reputationIsEnough(player, seen.listing())) return false;
        Offer now = offer(owner, seen.listing(), gameTime);
        return stock.reserveUse(now.shopId(), now.listing().ensureStableId(), now.sold(), now.listing().getMaxUses());
    }

    private Offer offer(NpcDefinition owner, TradeListing listing, long gameTime) throws IOException {
        String shop = owner.getId().toString();
        String id = listing.ensureStableId();
        stock.restockIfDue(shop, id, owner.getTrader().effectiveRestockInterval(listing), gameTime);
        return new Offer(shop, listing,
                stock.getUsesOrMigrateLegacy(shop, id, listing.legacyListingIdForMigration().orElse(null)));
    }

    private boolean reputationIsEnough(QuestPlayer player, TradeListing listing) {
        if (listing.getRequiredFaction() == null) return true;
        int start = registry.getFaction(listing.getRequiredFaction()).map(f -> f.getDefaultPoints()).orElse(0);
        return quests.progress(player).getFactionScore(listing.getRequiredFaction(), start)
                >= listing.getRequiredFactionPoints();
    }
}
