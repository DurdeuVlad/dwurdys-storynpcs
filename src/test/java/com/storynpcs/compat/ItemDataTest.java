package com.storynpcs.compat;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** NPC files made on 1.21.1 must keep item names, enchantments and dye on 1.20.1. */
class ItemDataTest {

    private static CompoundTag convert(String json) throws Exception {
        return ItemData.toTag(TagParser.parseTag(json));
    }

    @Test
    void namesLoreAndDyeMoveToTheDisplayTag() throws Exception {
        CompoundTag display = convert("""
                {"minecraft:custom_name":"\\"Dawnblade\\"","minecraft:lore":["\\"Old\\""],\
                "minecraft:dyed_color":{"rgb":255,"show_in_tooltip":true}}""").getCompound("display");
        assertEquals("\"Dawnblade\"", display.getString("Name"));
        assertEquals("\"Old\"", display.getList("Lore", 8).getString(0));
        assertEquals(255, display.getInt("color"));
    }

    @Test
    void customDataKeepsItsKindsOfNumbers() throws Exception {
        CompoundTag token = TagParser.parseTag("{kind:1b,token:500}");
        assertEquals(token, convert("{\"minecraft:custom_data\":\"{kind:1b,token:500}\"}"));
        assertEquals(token, convert("{\"minecraft:custom_data\":{kind:1b,token:500}}"));
    }

    @Test
    void enchantmentsBecomeAListOfIdsAndLevels() throws Exception {
        var list = convert("""
                {"minecraft:enchantments":{"levels":{"minecraft:sharpness":5,"minecraft:sweeping_edge":2}}}""")
                .getList("Enchantments", 10);
        assertEquals(2, list.size());
        assertTrue(list.toString().contains("minecraft:sharpness"));
        assertTrue(list.toString().contains("\"minecraft:sweeping\""), "renamed after 1.20.1");
    }

    @Test
    void simpleValuesPotionsAndCustomDataAreKept() throws Exception {
        CompoundTag tag = convert("""
                {"minecraft:damage":12,"minecraft:unbreakable":{},"minecraft:custom_model_data":7,\
                "minecraft:potion_contents":{"potion":"minecraft:swiftness"},\
                "minecraft:custom_data":{"pack":"x"}}""");
        assertEquals(12, tag.getInt("Damage"));
        assertTrue(tag.getBoolean("Unbreakable"));
        assertEquals(7, tag.getInt("CustomModelData"));
        assertEquals("minecraft:swiftness", tag.getString("Potion"));
        assertEquals("x", tag.getString("pack"));
    }

    @Test
    void a1201TagPassesThroughAndUnknownComponentsAreDropped() throws Exception {
        CompoundTag tag = convert("""
                {Damage:3,display:{Name:'"X"'},"!minecraft:lore":{},"minecraft:jukebox_playable":{song:"a"}}""");
        assertEquals(3, tag.getInt("Damage"));
        assertEquals("\"X\"", tag.getCompound("display").getString("Name"));
        assertEquals(2, tag.size());
    }
}
