package com.storynpcs.migration.cnpc;

import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What an NPC does for players: its role (shop, bank, hire ...) and its job (guard, bard ...). */
final class CnpcRoles {

    private static final int SHOP_SLOTS = 18;
    private static final int TICKS_PER_DAY = 24_000;

    private final CnpcExport export;
    private final String npcId;
    private final CompoundTag tag;
    private final CnpcNotes notes;
    private final Map<String, Object> doc;

    CnpcRoles(CnpcExport export, String npcId, CompoundTag tag, CnpcNotes notes, Map<String, Object> doc) {
        this.export = export;
        this.npcId = npcId;
        this.tag = tag;
        this.notes = notes;
        this.doc = doc;
    }

    void translate(List<CnpcTranslator.Output> out) {
        switch (tag.getIntOr("Role", 0)) {
            case 1 -> trader();
            case 2 -> hire();
            case 3 -> bank();
            case 4 -> notes.lost("Role", "its role as transporter: add the places it travels to by hand");
            case 5 -> {
                doc.put("postman", Map.of());
                notes.kept("Role", "the postman");
            }
            case 6 -> notes.lost("Role", "its role as companion that grows with the player");
            default -> { } // none, or the dialog role, which became a conversation
        }
        job();
    }

    // ---- shop ----

    private void trader() {
        CompoundTag shop = tag;
        String market = tag.getStringOr("TraderMarket", "").trim();
        if (!market.isEmpty()) {
            if (export.markets.containsKey(market)) {
                shop = export.markets.get(market);
            } else if (!tag.contains("TraderSold")) {
                notes.lost("TraderMarket", "the offers of the market \"" + market + "\": copy the \"markets\" folder too");
            }
        }
        boolean anyData = tag.getBooleanOr("TraderIgnoreNBT", false);
        boolean anyDamage = tag.getBooleanOr("TraderIgnoreDamage", false);
        Map<Integer, CnpcItem> prices = CnpcNbt.items(shop, "TraderCurrency", export.items);
        List<Map<String, Object>> listings = new ArrayList<>();
        CnpcNbt.items(shop, "TraderSold", export.items).forEach((slot, sold) -> {
            CnpcItem first = price(prices.get(slot), anyData, anyDamage);
            CnpcItem second = price(prices.get(slot + SHOP_SLOTS), anyData, anyDamage);
            if (first == null) {
                first = second;
                second = null;
            }
            String offer = "the offer " + sold.count() + " x " + sold.id();
            if (first == null) {
                notes.lost("TraderSold", offer + ", which has no price");
                return;
            }
            for (CnpcItem item : java.util.Arrays.asList(sold, first, second)) {
                if (item != null && !item.known()) {
                    notes.lost("TraderSold", offer + ", because no installed mod has " + item.id());
                    return;
                }
            }
            if (second != null && second.id().equals(first.id())) {
                if (first.count() + second.count() > 64 || !first.sameItem(second)) {
                    notes.lost("TraderSold", offer + ": it costs more than 64 x " + first.id()
                            + ", or two kinds of it");
                    return;
                }
                first = first.withCount(first.count() + second.count());
                second = null;
            }
            Map<String, Object> listing = new LinkedHashMap<>();
            listing.put("listingId", "slot_" + slot);
            item(listing, "offer", sold);
            item(listing, "price", first);
            if (second != null) item(listing, "secondaryPrice", second);
            listings.add(listing);
        });
        String name = tag.getStringOr("Title", "").trim();
        doc.put("trader", new LinkedHashMap<>(Map.of(
                "marketName", !market.isEmpty() ? market : name.isEmpty() ? tag.getStringOr("Name", "").trim() : name,
                "listings", listings)));
        notes.kept("TraderSold", listings.size() + " offers");
    }

    private static CnpcItem price(CnpcItem item, boolean anyData, boolean anyDamage) {
        if (item == null) return null;
        return anyData || anyDamage && item.data().contains("minecraft:damage") ? item.plain() : item;
    }

    private static void item(Map<String, Object> listing, String field, CnpcItem item) {
        listing.put(field + "ItemId", item.id());
        listing.put(field + "Count", Math.min(64, item.count()));
        if (!item.data().isEmpty()) listing.put(field + "ItemData", item.data());
    }

    // ---- hire ----

    private void hire() {
        Map<Integer, Integer> days = CnpcNbt.ints(tag, "MercenaryDayRates");
        Map<Integer, CnpcItem> prices = CnpcNbt.items(tag, "MercenaryInv", export.items);
        Map<String, Object> companion = new LinkedHashMap<>();
        boolean forever = tag.getBooleanOr("MercenaryInfiniteDays", false);
        var price = prices.entrySet().stream().findFirst().orElse(null);
        if (price != null && !forever) {
            int rate = Math.max(1, Math.min(100, days.getOrDefault(price.getKey(), 1)));
            companion.put("wageAmount", price.getValue().count());
            companion.put("wageIntervalTicks", rate * TICKS_PER_DAY);
            if (!price.getValue().id().equals("minecraft:emerald") || prices.size() > 1) {
                notes.lost("MercenaryInv", "the prices for hiring it: it now costs " + price.getValue().count()
                        + " emeralds for " + rate + (rate == 1 ? " day" : " days"));
            }
        }
        doc.put("companion", companion);
        for (String key : List.of("MercenaryDialogHired", "MercenaryDialogFarewell")) {
            String said = tag.getStringOr(key, "").trim();
            boolean usual = said.isEmpty() || said.startsWith("Yo {player}") || said.startsWith("Good bye")
                    || said.startsWith("Goodbye");
            if (!usual) notes.lost(key, "what it says when it is hired or leaves");
        }
        notes.kept("Role", "an NPC for hire");
    }

    // ---- bank ----

    private void bank() {
        CompoundTag bank = export.banks.get(tag.getIntOr("RoleBankID", 0));
        Map<String, Object> banker = new LinkedHashMap<>();
        String name = bank == null ? "" : bank.getStringOr("Username", "").trim();
        if (!name.isEmpty()) banker.put("bankName", name);
        if (bank != null && bank.getIntOr("MaxSlots", 0) > 0) {
            banker.put("maxTabs", Math.max(1, Math.min(6, bank.getIntOr("MaxSlots", 0))));
        }
        doc.put("banker", banker);
        notes.kept("Role", "a banker");
        notes.lost("RoleBankID", "what players keep in the old bank, and its prices: let them empty it first");
    }

    // ---- the dialog role: a small conversation of its own ----

    static String talk(CnpcExport export, String npcId, CompoundTag tag, CnpcNotes notes,
                       List<CnpcTranslator.Output> out) {
        if (tag.getIntOr("Role", 0) != 7 || tag.getStringOr("RoleDialog", "").isBlank()) return null;
        String id = npcId + "_talk";
        Map<Integer, String> answers = CnpcNbt.texts(tag, "RoleOptions");
        Map<Integer, String> replies = CnpcNbt.texts(tag, "RoleOptionTexts");
        Map<String, Object> nodes = new LinkedHashMap<>();
        List<Map<String, Object>> options = new ArrayList<>();
        List<Map<String, Object>> actions = new ArrayList<>();
        int quest = CnpcNbt.number(tag, "RoleQuestId", -1);
        if (quest > 0 && export.hasQuest(quest)) {
            actions.add(CnpcConditions.action("START_QUEST", CnpcText.questId(quest), ""));
        }
        nodes.put("start", node("start", tag.getStringOr("RoleDialog", ""), options, actions));
        answers.forEach((slot, answer) -> {
            if (answer.isBlank()) return;
            String reply = replies.getOrDefault(slot, "");
            Map<String, Object> option = new LinkedHashMap<>();
            option.put("text", CnpcText.said(answer).trim());
            if (reply.isBlank()) {
                option.put("targetNodeId", "start");
                option.put("actions", List.of(CnpcConditions.action("CLOSE_DIALOGUE", "", "")));
            } else {
                option.put("targetNodeId", "answer_" + slot);
                nodes.put("answer_" + slot, node("answer_" + slot, reply, List.of(), List.of()));
            }
            options.add(option);
        });
        Map<String, Object> graph = new LinkedHashMap<>();
        graph.put("schemaVersion", 1);
        graph.put("id", id);
        String name = tag.getStringOr("Name", "").trim();
        graph.put("title", name.isEmpty() ? "Talk" : name);
        graph.put("entryNodeId", "start");
        graph.put("nodes", nodes);
        out.add(new CnpcTranslator.Output("dialogue", npcId + " (dialog role)", name + " (dialog role)", graph, List.of()));
        notes.kept("RoleDialog", "a conversation");
        return id;
    }

    private static Map<String, Object> node(String id, String text, List<Map<String, Object>> options,
                                            List<Map<String, Object>> actions) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("id", id);
        node.put("text", CnpcText.said(text));
        node.put("actions", actions);
        node.put("options", options);
        return node;
    }

    // ---- jobs ----

    private void job() {
        switch (tag.getIntOr("NpcJob", 0)) {
            case 0 -> { }
            case 1 -> notes.lost("NpcJob", "its job as bard: the music " + tag.getStringOr("BardSong", "")
                    + " does not play");
            case 2 -> healer();
            case 3 -> {
                doc.put("job", Map.of("type", "GUARD"));
                notes.lost("GuardTargets", "the list of mobs it guards against: it now attacks every hostile mob nearby");
            }
            case 4 -> itemGiver();
            case 5 -> notes.lost("NpcJob", "its job of following the NPC \"" + tag.getStringOr("FollowingEntityName", "")
                    + "\"");
            case 6 -> notes.lost("NpcJob", "its job as spawner: set up a spawner by hand");
            case 7 -> notes.lost("NpcJob", "its job of talking with other NPCs");
            case 8 -> {
                doc.put("job", Map.of("type", "CHUNK_LOADER"));
                notes.kept("NpcJob", "the chunk loader");
            }
            case 9 -> notes.lost("NpcJob", "its job as puppet, with its poses");
            case 10 -> notes.lost("NpcJob", "its job as builder");
            case 11 -> {
                doc.put("job", Map.of("type", "FARMER", "farmHarvest", true));
                notes.kept("NpcJob", "the farmer");
            }
            default -> notes.lost("NpcJob", "its job, which StoryNPCs does not know");
        }
    }

    /** A CustomNPCs healer gives effects, which is what the bard does here. */
    private void healer() {
        Map<Integer, Integer> effects = CnpcNbt.ints(tag, "BeaconEffects");
        String effect = effects.keySet().stream().map(CnpcNpcs::effect)
                .filter(name -> name != null && !name.isEmpty()).findFirst().orElse(null);
        if (effect == null || tag.getIntOr("HealerType", 0) == 1) {
            notes.lost("NpcJob", "its job as healer: " + (effect == null ? "it gave no effect"
                    : "it gave effects to enemies"));
            return;
        }
        Map<String, Object> bard = new LinkedHashMap<>();
        bard.put("buffEffect", effect);
        bard.put("effectRadiusBlocks", (double) Math.max(1, Math.min(64, CnpcNbt.number(tag, "HealerRange", 8))));
        bard.put("cooldownTicks", Math.max(20, CnpcNbt.number(tag, "HealerSpeed", 20)));
        doc.put("bard", bard);
        notes.kept("BeaconEffects", "the effect it gives to players nearby");
        if (effects.size() > 1 || effects.values().stream().anyMatch(strength -> strength > 0)) {
            notes.lost("BeaconEffects", "the strength of its effect, and all effects but " + effect);
        }
    }

    private void itemGiver() {
        var gifts = CnpcNbt.items(tag, "igJobInventory", export.items).values().stream()
                .filter(CnpcItem::known).toList();
        if (gifts.isEmpty()) {
            notes.lost("igJobInventory", "the items it gives, which no installed mod has");
            return;
        }
        CnpcItem gift = gifts.getFirst();
        int cooldownType = tag.getIntOr("igCooldownType", 0);
        Map<String, Object> job = new LinkedHashMap<>();
        job.put("type", "ITEM_GIVER");
        job.put("itemId", gift.id());
        job.put("itemCount", Math.min(64, gift.count()));
        long ticks = cooldownType == 0 ? Math.max(0, tag.getIntOr("igCooldown", 0)) * 20L
                : cooldownType == 1 ? Integer.MAX_VALUE : TICKS_PER_DAY;
        job.put("interactionCooldownTicks", (int) Math.min(Integer.MAX_VALUE, ticks));
        doc.put("job", job);
        notes.kept("NpcJob", "the item giver");
        if (gifts.size() > 1) {
            notes.lost("igJobInventory", "the other " + (gifts.size() - 1) + " items it gives: only " + gift.id()
                    + " is left");
        }
        if (!gift.data().isEmpty()) notes.lost("igJobInventory", "the name and enchantments of the item it gives");
        if (cooldownType == 1) notes.lost("igCooldownType", "\"only once\": players get it again after a server restart");
        if (!CnpcConditions.read(tag.getCompoundOrEmpty("igAvailability"), export, new CnpcNotes()).isEmpty()) {
            notes.lost("igAvailability", "the conditions for getting its item");
        }
    }
}
