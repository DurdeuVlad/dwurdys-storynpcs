package com.storynpcs.domain.npc;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Target-equivalent NPC inventory: 4 armor slots, 3 weapon positions, and 21
 * API-addressable drop entries (indices 0–20) whose first 9 are the visible GUI
 * slots. Mutations are explicit and rejection-safe — an invalid slot, an empty
 * stack, or an out-of-range drop index fails without touching stored items.
 */
public class NpcInventory {

    public static final int DROP_SLOTS = 21;
    public static final int VISIBLE_DROP_SLOTS = 9;

    /** Equipment positions: 4 armor + 3 weapon slots. */
    public enum ItemSlot {
        HELMET,
        CHESTPLATE,
        LEGGINGS,
        BOOTS,
        RIGHT_HAND,
        LEFT_HAND,
        PROJECTILE
    }

    /**
     * VERIFIED_TARGET_SOURCE: the target's {@code lootMode} is an int —
     * {@code 0} drops items as world entities at the NPC position, {@code 1}
     * (GUI "inv.auto") transfers drops into the killer player's inventory with
     * leftovers staying in the world. {@link #NOTHING} is a StoryNPCs
     * extension that suppresses the authored drop table and inventory XP.
     */
    public enum LootMode {
        NORMAL,
        NOTHING,
        AUTO_PICKUP
    }

    /**
     * Who gets what this NPC drops. Except for {@link #ANYONE}, every player who is due gets a
     * roll of their own, and nobody else can pick it up.
     */
    public enum LootFor {
        /** What the server set as its rule ({@code loot.defaultRule}); without a setting {@link #ANYONE}. */
        DEFAULT,
        /** One roll, for whoever comes first. */
        ANYONE,
        /** The player with the last hit. */
        LAST_HIT,
        /** That player and the party members nearby. */
        PARTY,
        /** Everyone who fought the NPC or healed a fighter, and their party members nearby. */
        FIGHTERS
    }

    public enum EquipOutcome {
        EQUIPPED,
        REPLACED,
        REJECTED_EMPTY,
        REJECTED_INVALID_SLOT
    }

    /** Result of an equip attempt; {@code previous} holds the displaced stack. */
    public record EquipResult(EquipOutcome outcome, NpcItemStack previous) {
        public boolean applied() { return outcome == EquipOutcome.EQUIPPED || outcome == EquipOutcome.REPLACED; }
    }

    public enum DropOutcome {
        SET,
        CLEARED,
        REJECTED_INVALID_INDEX,
        REJECTED_INVALID_CHANCE,
        REJECTED_EMPTY
    }

    public record DropResult(DropOutcome outcome, int index) {
        public boolean applied() { return outcome == DropOutcome.SET || outcome == DropOutcome.CLEARED; }
    }

    /** One drop entry: the item plus its independent drop probability. */
    public static class DropEntry {
        @JsonProperty
        private NpcItemStack item;
        @JsonProperty
        private int chancePercent = 100;

        /** An NPC below this level does not drop it; 0 is any level. */
        @JsonProperty
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_DEFAULT)
        private int minLevel;
        /** An NPC above this level does not drop it; 0 is any level. */
        @JsonProperty
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_DEFAULT)
        private int maxLevel;

        public DropEntry() {}

        public DropEntry(NpcItemStack item, int chancePercent) {
            setItem(item);
            setChancePercent(chancePercent);
        }

        public NpcItemStack getItem() { return item; }
        public void setItem(NpcItemStack item) { this.item = item; }

        public int getChancePercent() { return chancePercent; }
        public void setChancePercent(int chancePercent) {
            if (chancePercent < 0 || chancePercent > 100) {
                throw new IllegalArgumentException("chancePercent must be between 0 and 100");
            }
            this.chancePercent = chancePercent;
        }

        public int getMinLevel() { return minLevel; }
        public void setMinLevel(int minLevel) { this.minLevel = level(minLevel); }

        public int getMaxLevel() { return maxLevel; }
        public void setMaxLevel(int maxLevel) { this.maxLevel = level(maxLevel); }

        private static int level(int level) {
            if (level < 0 || level > com.storynpcs.domain.level.LevelRange.HIGHEST) {
                throw new IllegalArgumentException("the level of a drop must be between 0 and "
                        + com.storynpcs.domain.level.LevelRange.HIGHEST);
            }
            return level;
        }

        /** @param level of the NPC, or 0 when it has none: then the levels of its drops do not matter */
        public boolean dropsAtLevel(int level) {
            return level < 1 || level >= minLevel && (maxLevel == 0 || level <= maxLevel);
        }
    }

    @JsonProperty
    private Map<ItemSlot, NpcItemStack> equipment = new EnumMap<>(ItemSlot.class);

    @JsonProperty
    private List<DropEntry> drops = freshDropList();

    @JsonProperty
    private LootMode lootMode = LootMode.NORMAL;

    @JsonProperty
    private LootFor lootFor = LootFor.DEFAULT;

    /**
     * Authored experience-drop range — mirrors the target's {@code MinExp} /
     * {@code MaxExp} NBT fields. A kill awards {@code minExp} plus a uniform
     * roll in {@code [0, maxExp - minExp)} when {@code maxExp > minExp}.
     */
    @JsonProperty
    private int minExp = 0;

    @JsonProperty
    private int maxExp = 0;

    /** Coins for whoever gets the loot: any number between these two. They grow with the level like the XP. */
    @JsonProperty
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_DEFAULT)
    private int minCoins;

    @JsonProperty
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_DEFAULT)
    private int maxCoins;

    public NpcInventory() {}

    private static List<DropEntry> freshDropList() {
        List<DropEntry> list = new ArrayList<>(DROP_SLOTS);
        for (int i = 0; i < DROP_SLOTS; i++) list.add(new DropEntry());
        return list;
    }

    public Map<ItemSlot, NpcItemStack> getEquipment() {
        return java.util.Collections.unmodifiableMap(equipment);
    }
    public void setEquipment(Map<ItemSlot, NpcItemStack> equipment) {
        this.equipment = new EnumMap<>(ItemSlot.class);
        if (equipment == null) return;
        for (Map.Entry<ItemSlot, NpcItemStack> entry : equipment.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                throw new IllegalArgumentException("equipment entries cannot be null");
            }
            this.equipment.put(entry.getKey(), entry.getValue());
        }
    }

    public List<DropEntry> getDrops() { return drops; }
    public void setDrops(List<DropEntry> drops) {
        if (drops != null && drops.size() > DROP_SLOTS) {
            throw new IllegalArgumentException("drops cannot exceed " + DROP_SLOTS + " entries");
        }
        List<DropEntry> staged = freshDropList();
        if (drops != null) {
            for (int i = 0; i < drops.size(); i++) {
                DropEntry entry = drops.get(i);
                if (entry != null) staged.set(i, entry);
            }
        }
        this.drops = staged;
    }

    public LootMode getLootMode() { return lootMode; }
    public void setLootMode(LootMode lootMode) {
        this.lootMode = lootMode != null ? lootMode : LootMode.NORMAL;
    }

    public LootFor getLootFor() { return lootFor; }
    public void setLootFor(LootFor lootFor) {
        this.lootFor = lootFor != null ? lootFor : LootFor.DEFAULT;
    }

    public int getMinExp() { return minExp; }
    public void setMinExp(int minExp) {
        if (minExp < 0) throw new IllegalArgumentException("minExp cannot be negative");
        this.minExp = minExp;
    }

    public int getMaxExp() { return maxExp; }
    public void setMaxExp(int maxExp) {
        if (maxExp < 0) throw new IllegalArgumentException("maxExp cannot be negative");
        this.maxExp = maxExp;
    }

    public int getMinCoins() { return minCoins; }
    public void setMinCoins(int minCoins) { this.minCoins = coins(minCoins); }

    public int getMaxCoins() { return maxCoins; }
    public void setMaxCoins(int maxCoins) { this.maxCoins = coins(maxCoins); }

    private static int coins(int amount) {
        if (amount < 0 || amount > ItemKind.MOST_COINS) {
            throw new IllegalArgumentException("coins must be between 0 and " + ItemKind.MOST_COINS);
        }
        return amount;
    }

    /** Equips a stack into a slot, returning the displaced stack when any. */
    public EquipResult equip(ItemSlot slot, NpcItemStack stack) {
        if (slot == null) return new EquipResult(EquipOutcome.REJECTED_INVALID_SLOT, null);
        if (stack == null) return new EquipResult(EquipOutcome.REJECTED_EMPTY, null);
        NpcItemStack previous = equipment.put(slot, stack);
        return new EquipResult(
                previous != null ? EquipOutcome.REPLACED : EquipOutcome.EQUIPPED, previous);
    }

    /** Removes and returns the stack in a slot, if occupied. */
    public Optional<NpcItemStack> unequip(ItemSlot slot) {
        if (slot == null) return Optional.empty();
        return Optional.ofNullable(equipment.remove(slot));
    }

    /**
     * Sets a drop slot; index must be within 0..20 and chance within 0..100. A drop that is there
     * already keeps the levels at which it falls.
     */
    public DropResult setDrop(int index, NpcItemStack item, int chancePercent) {
        if (index < 0 || index >= DROP_SLOTS) {
            return new DropResult(DropOutcome.REJECTED_INVALID_INDEX, index);
        }
        if (item == null) return new DropResult(DropOutcome.REJECTED_EMPTY, index);
        if (chancePercent < 0 || chancePercent > 100) {
            return new DropResult(DropOutcome.REJECTED_INVALID_CHANCE, index);
        }
        DropEntry entry = new DropEntry(item, chancePercent);
        DropEntry before = drops.get(index);
        if (before != null) {
            entry.minLevel = before.minLevel;
            entry.maxLevel = before.maxLevel;
        }
        drops.set(index, entry);
        return new DropResult(DropOutcome.SET, index);
    }

    public DropResult clearDrop(int index) {
        if (index < 0 || index >= DROP_SLOTS) {
            return new DropResult(DropOutcome.REJECTED_INVALID_INDEX, index);
        }
        drops.set(index, new DropEntry());
        return new DropResult(DropOutcome.CLEARED, index);
    }

    /** Item ids across equipment and occupied drops — the legacy flat inventory view. */
    public List<String> legacyItemIds() {
        List<String> ids = new ArrayList<>();
        for (NpcItemStack stack : equipment.values()) {
            if (stack != null) ids.add(stack.itemId().toString());
        }
        for (DropEntry drop : drops) {
            if (drop != null && drop.getItem() != null) ids.add(drop.getItem().itemId().toString());
        }
        return ids;
    }

    /**
     * Dual-shape deserialization: the structured object form round-trips, and the
     * legacy {@code inventory: ["namespace:item", ...]} string list migrates onto
     * the visible drop slots at 100% chance — nothing is silently dropped.
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static NpcInventory fromJsonNode(JsonNode node) {
        NpcInventory inventory = new NpcInventory();
        if (node == null || node.isNull()) return inventory;
        if (node.isArray()) {
            if (node.size() > DROP_SLOTS) {
                throw new IllegalArgumentException(
                        "legacy inventory exceeds " + DROP_SLOTS + " supported drop slots");
            }
            int slot = 0;
            for (JsonNode element : node) {
                if (!element.isTextual()) {
                    throw new IllegalArgumentException("legacy inventory entries must be item-id strings");
                }
                inventory.setDrop(slot++, NpcItemStack.single(NamespacedId.of(element.asText())), 100);
            }
            return inventory;
        }
        if (node.isObject()) {
            // Strict boundary (issue #55 / P2-1): unknown keys, unknown slot
            // names, malformed stacks, and out-of-range values are rejected
            // with field-path diagnostics instead of being silently dropped.
            for (Iterator<String> it = node.fieldNames(); it.hasNext();) {
                String key = it.next();
                if (!key.equals("equipment") && !key.equals("drops") && !key.equals("lootMode")
                        && !key.equals("lootFor")
                        && !key.equals("minExp") && !key.equals("maxExp")
                        && !key.equals("minCoins") && !key.equals("maxCoins")) {
                    throw new IllegalArgumentException("inventory." + key + ": unknown field");
                }
            }
            JsonNode equipment = node.get("equipment");
            if (equipment != null) {
                if (!equipment.isObject()) {
                    throw new IllegalArgumentException("inventory.equipment must be a slot-name mapping");
                }
                for (Iterator<Map.Entry<String, JsonNode>> it = equipment.fields(); it.hasNext();) {
                    Map.Entry<String, JsonNode> field = it.next();
                    ItemSlot slot;
                    try {
                        slot = ItemSlot.valueOf(field.getKey().trim().toUpperCase());
                    } catch (IllegalArgumentException e) {
                        throw new IllegalArgumentException(
                                "inventory.equipment." + field.getKey() + ": unknown equipment slot");
                    }
                    inventory.equip(slot, requireItem(field.getValue(),
                            "inventory.equipment." + field.getKey()));
                }
            }
            JsonNode drops = node.get("drops");
            if (drops != null) {
                if (!drops.isArray()) {
                    throw new IllegalArgumentException("inventory.drops must be an array");
                }
                if (drops.size() > DROP_SLOTS) {
                    throw new IllegalArgumentException("drops exceeds " + DROP_SLOTS + " supported slots");
                }
                int index = 0;
                for (JsonNode drop : drops) {
                    if (!drop.isObject()) {
                        throw new IllegalArgumentException(
                                "inventory.drops[" + index + "] must be an object with item/chancePercent");
                    }
                    rejectUnknownKeys(drop, java.util.Set.of("item", "chancePercent", "minLevel", "maxLevel"),
                            "inventory.drops[" + index + "]");
                    JsonNode itemNode = drop.get("item");
                    if (itemNode == null || itemNode.isNull()) {
                        index++; // serialized empty slot — a gap, not dropped content
                        continue;
                    }
                    NpcItemStack item = requireItem(itemNode, "inventory.drops[" + index + "].item");
                    int chance = requireBoundedInt(drop.get("chancePercent"),
                            "inventory.drops[" + index + "].chancePercent", 0, 100, 100);
                    inventory.setDrop(index, item, chance);
                    int highest = com.storynpcs.domain.level.LevelRange.HIGHEST;
                    DropEntry entry = inventory.drops.get(index);
                    entry.setMinLevel(requireBoundedInt(drop.get("minLevel"),
                            "inventory.drops[" + index + "].minLevel", 0, highest, 0));
                    entry.setMaxLevel(requireBoundedInt(drop.get("maxLevel"),
                            "inventory.drops[" + index + "].maxLevel", 0, highest, 0));
                    index++;
                }
            }
            JsonNode lootMode = node.get("lootMode");
            if (lootMode != null) {
                if (!lootMode.isTextual()) {
                    throw new IllegalArgumentException("inventory.lootMode must be a string");
                }
                try {
                    inventory.setLootMode(LootMode.valueOf(lootMode.asText().trim().toUpperCase()));
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException(
                            "inventory.lootMode: unknown value '" + lootMode.asText() + "'");
                }
            }
            JsonNode lootFor = node.get("lootFor");
            if (lootFor != null) {
                if (!lootFor.isTextual()) {
                    throw new IllegalArgumentException("inventory.lootFor must be a string");
                }
                try {
                    inventory.setLootFor(LootFor.valueOf(lootFor.asText().trim().toUpperCase(java.util.Locale.ROOT)));
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException(
                            "inventory.lootFor: unknown value '" + lootFor.asText() + "'");
                }
            }
            inventory.setMinExp(requireBoundedInt(node.get("minExp"),
                    "inventory.minExp", 0, Integer.MAX_VALUE, 0));
            inventory.setMaxExp(requireBoundedInt(node.get("maxExp"),
                    "inventory.maxExp", 0, Integer.MAX_VALUE, 0));
            inventory.setMinCoins(requireBoundedInt(node.get("minCoins"),
                    "inventory.minCoins", 0, ItemKind.MOST_COINS, 0));
            inventory.setMaxCoins(requireBoundedInt(node.get("maxCoins"),
                    "inventory.maxCoins", 0, ItemKind.MOST_COINS, 0));
            return inventory;
        }
        throw new IllegalArgumentException("inventory must be an object or legacy item-id array");
    }

    private static void rejectUnknownKeys(JsonNode object, java.util.Set<String> known,
                                          String fieldPath) {
        for (Iterator<String> it = object.fieldNames(); it.hasNext();) {
            String key = it.next();
            if (!known.contains(key)) {
                throw new IllegalArgumentException(fieldPath + "." + key + ": unknown field");
            }
        }
    }

    private static int requireBoundedInt(JsonNode node, String fieldPath, int min, int max,
                                         int defaultValue) {
        if (node == null || node.isNull()) return defaultValue;
        if (!node.isIntegralNumber() || !node.canConvertToInt()) {
            throw new IllegalArgumentException(fieldPath + " must be an integer, got " + node);
        }
        int value = node.intValue();
        if (value < min || value > max) {
            throw new IllegalArgumentException(
                    fieldPath + " must be " + min + ".." + max + ", got " + value);
        }
        return value;
    }

    private static NpcItemStack requireItem(JsonNode node, String fieldPath) {
        if (node == null || !node.isObject()) {
            throw new IllegalArgumentException(
                    fieldPath + ": malformed item stack (requires an object with itemId)");
        }
        rejectUnknownKeys(node, java.util.Set.of("itemId", "count", "components"), fieldPath);
        JsonNode id = node.get("itemId");
        if (id == null || !id.isTextual() || id.asText().isBlank()) {
            throw new IllegalArgumentException(fieldPath + ".itemId: textual namespaced id required");
        }
        int count = requireBoundedInt(node.get("count"), fieldPath + ".count",
                1, NpcItemStack.MAX_COUNT, 1);
        JsonNode componentsNode = node.get("components");
        if (componentsNode != null && !componentsNode.isNull() && !componentsNode.isTextual()) {
            throw new IllegalArgumentException(fieldPath + ".components must be a string");
        }
        String components = componentsNode != null ? componentsNode.asText("") : "";
        return new NpcItemStack(NamespacedId.of(id.asText()), count, components);
    }

}
