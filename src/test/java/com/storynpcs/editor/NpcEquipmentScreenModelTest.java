package com.storynpcs.editor;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDefinitionSerde;
import com.storynpcs.domain.npc.NpcInventory.ItemSlot;
import com.storynpcs.domain.npc.NpcInventory.LootMode;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.editor.NpcEquipmentScreenModel.Slot;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NpcEquipmentScreenModelTest {

    private static final NamespacedId SWORD = NamespacedId.of("minecraft:iron_sword");
    private static final NamespacedId EMERALD = NamespacedId.of("minecraft:emerald");

    private final NpcEquipmentScreenModel model = new NpcEquipmentScreenModel(
            new NpcDefinition(NamespacedId.of("storynpcs:test_npc"), "Test NPC"));

    @Test
    void equipmentAndDropsSurviveTheSavePayload() {
        model.select(Slot.of(ItemSlot.RIGHT_HAND));
        model.put(NpcItemStack.of(SWORD, 5, "{\"minecraft:damage\":3}"));
        model.select(Slot.ofDrop(2));
        model.put(NpcItemStack.of(EMERALD, 4, ""));
        assertTrue(model.setChance("25"));

        var saved = NpcDefinitionSerde.fromJson(NpcDefinitionSerde.toJson(model.getNpc())).orElseThrow().getInventory();
        assertEquals(NpcItemStack.of(SWORD, 1, "{\"minecraft:damage\":3}"), saved.getEquipment().get(ItemSlot.RIGHT_HAND));
        assertEquals(NpcItemStack.of(EMERALD, 4, ""), saved.getDrops().get(2).getItem());
        assertEquals(25, saved.getDrops().get(2).getChancePercent());
    }

    @Test
    void typingAnotherItemDropsTheOldDetailsButKeepsCountAndChance() {
        model.select(Slot.ofDrop(0));
        model.put(NpcItemStack.of(SWORD, 3, "{\"minecraft:damage\":3}"));
        model.setChance("40");

        model.putItem(SWORD);
        assertEquals("{\"minecraft:damage\":3}", model.selectedStack().components());

        model.putItem(EMERALD);
        assertEquals(NpcItemStack.of(EMERALD, 3, ""), model.selectedStack());
        assertEquals(40, model.chance());
    }

    @Test
    void badNumbersAreRefusedAndChangeNothing() {
        model.select(Slot.ofDrop(0));
        assertFalse(model.setCount("3"), "an empty slot has no count");
        model.put(NpcItemStack.single(EMERALD));
        for (String bad : new String[] {"", "0", "100", "x"}) assertFalse(model.setCount(bad), bad);
        for (String bad : new String[] {"", "-1", "101", "x"}) assertFalse(model.setChance(bad), bad);
        assertEquals(1, model.selectedStack().count());
        assertEquals(100, model.chance());
    }

    @Test
    void clearingEmptiesOnlyThatSlot() {
        model.select(Slot.of(ItemSlot.HELMET));
        model.put(NpcItemStack.single(SWORD));
        model.select(Slot.ofDrop(1));
        model.put(NpcItemStack.single(EMERALD));

        model.clear(Slot.ofDrop(1));
        assertNull(model.selectedStack());
        assertNotNull(model.stackIn(Slot.of(ItemSlot.HELMET)));
        model.clear(Slot.of(ItemSlot.HELMET));
        assertNull(model.stackIn(Slot.of(ItemSlot.HELMET)));
    }

    @Test
    void lootModeCyclesThroughAll() {
        assertEquals(LootMode.NORMAL, model.getLootMode());
        for (int i = 0; i < LootMode.values().length; i++) model.cycleLootMode();
        assertEquals(LootMode.NORMAL, model.getLootMode());
    }
}
