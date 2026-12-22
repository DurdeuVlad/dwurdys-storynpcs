package com.storynpcs.editor;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcInventory;
import com.storynpcs.domain.npc.NpcInventory.ItemSlot;
import com.storynpcs.domain.npc.NpcItemStack;

import java.util.Objects;

/**
 * Pure client-side state for {@link com.storynpcs.client.gui.NpcEquipmentScreen}:
 * which slot is selected and what happens to it. Edits land on the detached
 * {@link NpcDefinition} and are saved whole through the existing NPC save path,
 * so the server validates them exactly like a YAML file.
 */
public final class NpcEquipmentScreenModel {

    /** Drop rows the screen shows; a definition may hold more, which stay untouched. */
    public static final int DROP_SLOTS = NpcInventory.VISIBLE_DROP_SLOTS;

    /** Either an equipment slot, or a drop index when {@code equipment} is null. */
    public record Slot(ItemSlot equipment, int drop) {
        public static Slot of(ItemSlot slot) {
            return new Slot(Objects.requireNonNull(slot), -1);
        }

        public static Slot ofDrop(int index) {
            if (index < 0 || index >= DROP_SLOTS) throw new IllegalArgumentException("drop index " + index);
            return new Slot(null, index);
        }

        public boolean isDrop() { return equipment == null; }
    }

    private final NpcDefinition npc;
    private Slot selected = Slot.of(ItemSlot.RIGHT_HAND);

    public NpcEquipmentScreenModel(NpcDefinition npc) {
        this.npc = Objects.requireNonNull(npc);
        if (npc.getInventory() == null) npc.setInventory(new NpcInventory());
    }

    public NpcDefinition getNpc() { return npc; }

    public Slot getSelected() { return selected; }
    public void select(Slot slot) { this.selected = Objects.requireNonNull(slot); }

    /** The stack in a slot, or null when it is empty. */
    public NpcItemStack stackIn(Slot slot) {
        return slot.isDrop()
                ? npc.getInventory().getDrops().get(slot.drop()).getItem()
                : npc.getInventory().getEquipment().get(slot.equipment());
    }

    public NpcItemStack selectedStack() { return stackIn(selected); }

    /** Puts a stack in the selected slot; a drop keeps its chance, worn items count as one. */
    public void put(NpcItemStack stack) {
        Objects.requireNonNull(stack);
        if (selected.isDrop()) {
            npc.getInventory().setDrop(selected.drop(), stack, chance());
        } else {
            npc.getInventory().equip(selected.equipment(),
                    NpcItemStack.of(stack.itemId(), 1, stack.components()));
        }
    }

    /** Changes only the item id; a different item loses the old one's enchantments. */
    public void putItem(NamespacedId itemId) {
        NpcItemStack current = selectedStack();
        if (current != null && current.itemId().equals(itemId)) return;
        put(NpcItemStack.of(itemId, current != null ? current.count() : 1, ""));
    }

    public void clear(Slot slot) {
        if (slot.isDrop()) {
            npc.getInventory().clearDrop(slot.drop());
        } else {
            npc.getInventory().unequip(slot.equipment());
        }
    }

    /** @return false when the text is not a count from 1 to 99, or the slot holds no drop. */
    public boolean setCount(String text) {
        NpcItemStack current = selectedStack();
        Integer count = parse(text, 1, NpcItemStack.MAX_COUNT);
        if (count == null || current == null || !selected.isDrop()) return false;
        put(NpcItemStack.of(current.itemId(), count, current.components()));
        return true;
    }

    /** Drop chance of the selected slot in percent; 100 for equipment. */
    public int chance() {
        return selected.isDrop() ? npc.getInventory().getDrops().get(selected.drop()).getChancePercent() : 100;
    }

    /** @return false when the text is not a whole percentage, or the slot holds no drop. */
    public boolean setChance(String text) {
        NpcItemStack current = selectedStack();
        Integer chance = parse(text, 0, 100);
        if (chance == null || current == null || !selected.isDrop()) return false;
        npc.getInventory().setDrop(selected.drop(), current, chance);
        return true;
    }

    public NpcInventory.LootMode getLootMode() { return npc.getInventory().getLootMode(); }

    public void cycleLootMode() {
        NpcInventory.LootMode[] modes = NpcInventory.LootMode.values();
        npc.getInventory().setLootMode(modes[(getLootMode().ordinal() + 1) % modes.length]);
    }

    private static Integer parse(String text, int min, int max) {
        try {
            int value = Integer.parseInt(text.trim());
            return value >= min && value <= max ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
