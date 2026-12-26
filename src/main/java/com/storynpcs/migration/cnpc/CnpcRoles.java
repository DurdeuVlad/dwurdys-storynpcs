package com.storynpcs.migration.cnpc;

import com.storynpcs.domain.job.JobConfig;
import com.storynpcs.domain.job.JobEffect;
import com.storynpcs.domain.npc.NpcItemStack;
import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
            case 4 -> {
                Map<String, Object> travel = CnpcPlaces.transporter(export, tag, notes);
                if (travel != null) doc.put("transporter", travel);
            }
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
            String item = kind(price.getValue(), "MercenaryInv", "the price for hiring it");
            if (item != null) companion.put("wageItem", item);
            if (prices.size() > 1) {
                notes.lost("MercenaryInv", "the other prices for hiring it: it now costs " + price.getValue().count()
                        + " x " + (item == null ? "minecraft:emerald" : price.getValue().id()) + " for " + rate
                        + (rate == 1 ? " day" : " days"));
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
        if (bank == null) {
            notes.lost("RoleBankID", "the price of more room in the bank: copy the file \"bank.dat\" too");
        } else {
            roomPrice(bank, banker);
        }
    }

    /** There each compartment has a price of its own, here all cost the same. */
    private void roomPrice(CompoundTag bank, Map<String, Object> banker) {
        int free = Math.max(1, bank.getIntOr("StartSlots", 0));
        List<CnpcItem> prices = CnpcNbt.items(bank, "BankCurrency", export.items).entrySet().stream()
                .filter(price -> price.getKey() >= free && price.getKey() < bank.getIntOr("MaxSlots", 0))
                .map(Map.Entry::getValue).toList();
        if (prices.isEmpty()) {
            if (bank.getIntOr("MaxSlots", 0) > free) {
                notes.lost("BankCurrency", "how players get more room in the bank, which had no price: set one");
            }
        } else {
            CnpcItem price = prices.getFirst();
            banker.put("tabUpgradeCost", price.count());
            String item = kind(price, "BankCurrency", "the price of more room in the bank");
            if (item != null) banker.put("tabUpgradeItem", item);
            notes.kept("BankCurrency", "the price of more room in the bank");
            if (prices.stream().anyMatch(other -> !other.equals(price))) {
                notes.lost("BankCurrency", "the other prices of more room in the bank: each tab now costs "
                        + price.count() + " x " + (item == null ? "minecraft:emerald" : price.id()));
            }
        }
        if (free > 1) {
            notes.lost("StartSlots", "the " + free + " tabs that every new player had: they now start with one");
        }
    }

    /** The item as prices name it, or null when no installed mod has it. */
    private String kind(CnpcItem item, String field, String what) {
        if (!item.known()) {
            notes.lost(field, what + ", because no installed mod has " + item.id() + ": it is now in emeralds");
            return null;
        }
        return item.id() + item.data();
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
            case 3 -> guard();
            case 4 -> itemGiver();
            case 5 -> notes.lost("NpcJob", "its job of following the NPC \"" + tag.getStringOr("FollowingEntityName", "")
                    + "\"");
            case 6 -> summoner();
            case 7 -> notes.lost("NpcJob", "its job of talking with other NPCs");
            case 8 -> {
                doc.put("job", Map.of("type", "CHUNK_LOADER"));
                notes.kept("NpcJob", "the chunk loader");
            }
            case 9 -> notes.lost("NpcJob", "its job as puppet, with its poses");
            case 10 -> {
                job("BUILDER"); // without a building of its own it works at the Building Sites nearby
                notes.kept("NpcJob", "the builder, who works at the Building Sites nearby");
            }
            case 11 -> {
                doc.put("job", Map.of("type", "FARMER", "farmHarvest", true));
                notes.kept("NpcJob", "the farmer");
            }
            default -> notes.lost("NpcJob", "its job, which StoryNPCs does not know");
        }
    }

    /** A healer there gives effects of five seconds and no health of its own. */
    private void healer() {
        List<Map<String, Object>> effects = new ArrayList<>();
        CnpcNbt.ints(tag, "BeaconEffects").forEach((number, strength) -> {
            String effect = CnpcNpcs.effect(number);
            if (effect == null || effect.isEmpty()) {
                notes.lost("BeaconEffects", "one of its effects, number " + number + ", which Minecraft does not have");
            } else if (effects.size() == JobConfig.MAX_EFFECTS) {
                notes.lost("BeaconEffects", "the effect " + effect + ": there is room for " + JobConfig.MAX_EFFECTS);
            } else {
                effects.add(Map.of("effect", effect,
                        "amplifier", Math.max(0, Math.min(JobEffect.MAX_AMPLIFIER, strength))));
            }
        });
        if (effects.isEmpty()) {
            notes.lost("NpcJob", "its job as healer: it gave no effect");
            return;
        }
        Map<String, Object> job = job("HEALER");
        job.put("healAmount", 0.0);
        job.put("healEffects", effects);
        job.put("healEffectTicks", 100);
        job.put("healWho", switch (CnpcNbt.number(tag, "HealerType", 2)) {
            case 0 -> "FRIENDS";
            case 1 -> "ENEMIES";
            default -> "EVERYONE";
        });
        job.put("effectRadiusBlocks", (double) Math.max(1, Math.min(64, CnpcNbt.number(tag, "HealerRange", 8))));
        job.put("tickPeriod", Math.max(1, Math.min(72_000, CnpcNbt.number(tag, "HealerSpeed", 20))));
        notes.kept("BeaconEffects", "the healer with its effects");
    }

    /** It attacks the mobs on its list, saved as "entity.minecraft.zombie", and no others. */
    private void guard() {
        Set<String> mobs = new LinkedHashSet<>();
        for (CompoundTag entry : CnpcNbt.compounds(tag, "GuardTargets")) {
            String target = entry.getStringOr("Line", "");
            String[] parts = target.split("\\.", 3);
            String mob = parts.length == 3 ? parts[1] + ":" + parts[2] : "";
            if (!CnpcText.isId(mob) || mob.startsWith("customnpcs:")) {
                notes.lost("GuardTargets", "\"" + target + "\" on the list of mobs it attacks");
            } else if (mobs.size() == JobConfig.MAX_GUARD_MOBS) {
                notes.lost("GuardTargets", mob + " on the list of mobs it attacks, which is full");
                break;
            } else {
                mobs.add(mob);
            }
        }
        Map<String, Object> job = job("GUARD");
        job.put("guardAgainst", "LISTED");
        job.put("guardAlso", List.copyOf(mobs));
        notes.kept("GuardTargets", "the guard with its list of " + mobs.size() + " mobs");
    }

    /** It calls its clones once it fights: the next one, all of them, or any one. */
    private void summoner() {
        Set<String> called = new LinkedHashSet<>();
        for (CompoundTag clone : CnpcNbt.compounds(tag, "SpawnerData")) {
            String name = clone.getStringOr("name", "").trim();
            String npc = export.npcNamed(name);
            if (npc != null) {
                called.add(npc);
            } else if (!name.isEmpty()) {
                notes.lost("SpawnerData", "that it calls \"" + name + "\", which is not among the imported NPCs");
            }
        }
        if (called.isEmpty()) {
            notes.lost("NpcJob", "its job as spawner: it has nobody to call");
            return;
        }
        int type = tag.getIntOr("SpawnerType", 0);
        int atOnce = type == 1 ? called.size() : 1;
        Map<String, Object> job = job("SPAWNER");
        job.put("spawns", List.copyOf(called));
        job.put("spawnOrder", type == 2 ? "RANDOM" : "IN_TURN");
        job.put("spawnWhen", "FIGHTING");
        job.put("spawnCount", atOnce);
        job.put("maxSpawnedAlive", atOnce);
        job.put("spawnsLeave", !tag.contains("DespawnOnTargetLost") || tag.getBooleanOr("DespawnOnTargetLost", false));
        notes.kept("SpawnerData", "calling " + called.size() + (called.size() == 1 ? " NPC" : " NPCs") + " in a fight");
        if (!tag.getBooleanOr("SpawnerDoesntDie", false)) {
            notes.lost("SpawnerDoesntDie", "that it disappears after the last one it called has died");
        }
        if (type != 2) {
            notes.lost("SpawnerType", "that it calls each of them once in a fight: it now replaces those who die");
        }
        if (tag.getIntOr("SpawnerXOffset", 0) != 0 || tag.getIntOr("SpawnerYOffset", 0) != 0
                || tag.getIntOr("SpawnerZOffset", 0) != 0) {
            notes.lost("SpawnerXOffset", "the exact spot where they appear: it is now beside the NPC");
        }
    }

    private void itemGiver() {
        List<Map<String, Object>> gifts = new ArrayList<>();
        for (CnpcItem gift : CnpcNbt.items(tag, "igJobInventory", export.items).values()) {
            if (!gift.known()) {
                notes.lost("igJobInventory", gift.id() + " from the items it gives, which no installed mod has");
                continue;
            }
            Map<String, Object> stack = new LinkedHashMap<>();
            stack.put("itemId", gift.id());
            stack.put("count", Math.min(NpcItemStack.MAX_COUNT, gift.count()));
            if (!gift.data().isEmpty()) stack.put("components", gift.data());
            gifts.add(stack);
        }
        if (gifts.isEmpty()) {
            notes.lost("NpcJob", "its job as item giver: it has nothing to give");
            return;
        }
        Map<String, Object> job = job("ITEM_GIVER");
        job.put("gifts", gifts);
        int method = tag.getIntOr("igGivingMethod", 0);
        job.put("giftMode", switch (method) {
            case 1 -> "ALL";
            case 2, 3 -> "MISSING";
            default -> "RANDOM";
        });
        if (gifts.size() > 1 && method == 3) {
            notes.lost("igGivingMethod", "that it gives only to players who have none of its items: "
                    + "they now get whatever they do not carry");
        } else if (gifts.size() > 1 && method == 4) {
            notes.lost("igGivingMethod", "the order of its items: it now gives one of them by chance");
        }
        job.put("giftRepeat", switch (tag.getIntOr("igCooldownType", 0)) {
            case 1 -> "ONCE";
            case 2 -> "DAILY";
            default -> "TIMER";
        });
        job.put("interactionCooldownTicks",
                (int) Math.min(Integer.MAX_VALUE, Math.max(0, CnpcNbt.number(tag, "igCooldown", 10)) * 20L));
        if (CnpcNbt.compounds(tag, "igLines").stream().map(line -> line.getStringOr("Line", "").trim())
                .anyMatch(line -> !line.isEmpty() && !line.equals("Have these items {player}"))) {
            notes.lost("igLines", "what it says when it gives something");
        }
        var conditions = CnpcConditions.read(tag.getCompoundOrEmpty("igAvailability"), export, notes);
        if (conditions.size() > JobConfig.MAX_GIFT_CONDITIONS) {
            notes.lost("igAvailability", "some of the conditions for getting its items");
            conditions = conditions.subList(0, JobConfig.MAX_GIFT_CONDITIONS);
        }
        if (!conditions.isEmpty()) job.put("giftConditions", conditions);
        notes.kept("igJobInventory", "the item giver with " + gifts.size() + (gifts.size() == 1 ? " item" : " items"));
    }

    private Map<String, Object> job(String type) {
        Map<String, Object> job = new LinkedHashMap<>();
        job.put("type", type);
        doc.put("job", job);
        return job;
    }
}
