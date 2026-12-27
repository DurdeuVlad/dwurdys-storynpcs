package com.storynpcs.domain.npc;

import com.storynpcs.domain.common.ItemKind;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What stands in a player's log of a boss: each item that it can drop, once. An item is known by its
 * id and data, not by its slot, so that the log stays right when the drops are put in another order.
 */
public final class DropLog {

    /** @param chancePercent how likely at least one of its slots drops it, for an NPC without a level */
    public record Slot(ItemKind item, int chancePercent) {
        public String key() { return item.toString(); }
    }

    private DropLog() {}

    /** Bosses have a log: every NPC with a health bar on top of the screen or with a boss fight. */
    public static boolean isBoss(NpcDefinition npc) {
        return npc.getDisplay() != null && npc.getDisplay().getBossBarMode() != 0
                || npc.getBoss() != null && npc.getBoss().isEnabled();
    }

    public static String key(NpcItemStack item) { return kind(item).toString(); }

    private static ItemKind kind(NpcItemStack item) {
        String data = item.components().trim();
        return new ItemKind(item.itemId(), data.startsWith("{") ? data : "");
    }

    /** In the order of the drops; without those that can never fall. */
    public static List<Slot> of(NpcInventory inventory) {
        if (inventory == null || inventory.getLootMode() == NpcInventory.LootMode.NOTHING) return List.of();
        Map<ItemKind, Double> missed = new LinkedHashMap<>();
        for (NpcInventory.DropEntry drop : inventory.getDrops()) {
            if (drop == null || drop.getItem() == null || drop.getChancePercent() < 1) continue;
            missed.merge(kind(drop.getItem()), 1 - drop.getChancePercent() / 100.0, (a, b) -> a * b);
        }
        return missed.entrySet().stream()
                .map(e -> new Slot(e.getKey(), Math.max(1, (int) Math.round(100 * (1 - e.getValue()))))).toList();
    }

    /** How many of these items a player has got at least once. */
    public static int found(List<Slot> slots, Map<String, Integer> found) {
        return (int) slots.stream().filter(slot -> found.getOrDefault(slot.key(), 0) > 0).count();
    }
}
