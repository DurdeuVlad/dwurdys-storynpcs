package com.storynpcs.item;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.JsonParser;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.TagParser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SavedItemDataTest {

    /** Written by StoryNPCs 1.2.0 on a Minecraft 1.20.1 server. */
    private static JsonNode vault;

    @BeforeAll
    static void load() throws Exception {
        SharedConstants.tryDetectVersion();
        try (var in = SavedItemDataTest.class.getResourceAsStream("/fixtures/mc1.20.1/bank-vault.json")) {
            vault = new ObjectMapper().readTree(in).path("data").path("tabs").path("0");
        }
    }

    private static CompoundTag converted(int slot) throws Exception {
        JsonNode item = vault.path(slot);
        CompoundTag stack = SavedItemData.currentFormat(TagParser.parseCompoundFully(item.path("tag").asText()));
        assertThat(stack.getStringOr("id", "")).isEqualTo(item.path("itemId").asText());
        assertThat(stack.getIntOr("count", 0)).isEqualTo(item.path("count").asInt());
        return stack.getCompoundOrEmpty("components");
    }

    private static CompoundTag upgraded(String stackFrom1211) throws Exception {
        return SavedItemData.currentFormat(TagParser.parseCompoundFully(stackFrom1211)).getCompoundOrEmpty("components");
    }

    @Test
    void bankItemsFromMinecraft1201KeepTheirData() throws Exception {
        CompoundTag sword = converted(0);
        CompoundTag name = sword.getCompoundOrEmpty("minecraft:custom_name");
        assertThat(name.getStringOr("text", "")).isEqualTo("Dawnbreaker");
        assertThat(name.getStringOr("color", "")).isEqualTo("gold");
        assertThat(sword.getIntOr("minecraft:damage", 0)).isEqualTo(100);
        CompoundTag enchantments = sword.getCompoundOrEmpty("minecraft:enchantments");
        assertThat(enchantments.getIntOr("minecraft:sharpness", 0)).isEqualTo(5);
        assertThat(enchantments.getIntOr("minecraft:sweeping_edge", 0)).isEqualTo(3);

        assertThat(converted(1).getCompoundOrEmpty("minecraft:potion_contents").getStringOr("potion", ""))
                .isEqualTo("minecraft:strong_healing");
        assertThat(converted(2).getCompoundOrEmpty("minecraft:stored_enchantments")
                .getIntOr("minecraft:mending", 0)).isEqualTo(1);
        assertThat(converted(3).getListOrEmpty("minecraft:container").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("item").getIntOr("count", 0)).isEqualTo(32);
        // What another mod stored on a stack stays on it.
        assertThat(converted(4).getCompoundOrEmpty("minecraft:custom_data").getCompoundOrEmpty("somemod")
                .getIntOr("energy", 0)).isEqualTo(500);
        assertThat(converted(6).getIntOr("minecraft:dyed_color", 0)).isEqualTo(0xFF0000);
    }

    @Test
    void bankItemsFromMinecraft1211KeepTheirData() throws Exception {
        CompoundTag sword = upgraded("""
                {id:"minecraft:diamond_sword",count:1,components:{
                "minecraft:custom_name":'{"color":"gold","text":"Dawnbreaker"}',
                "minecraft:lore":['"Forged at dawn"'],
                "minecraft:damage":100,
                "minecraft:enchantments":{levels:{"minecraft:sharpness":5}}}}""");
        assertThat(sword.getCompoundOrEmpty("minecraft:custom_name").getStringOr("text", "")).isEqualTo("Dawnbreaker");
        assertThat(sword.getListOrEmpty("minecraft:lore").getStringOr(0, "")).isEqualTo("Forged at dawn");
        assertThat(sword.getIntOr("minecraft:damage", 0)).isEqualTo(100);
        assertThat(sword.getCompoundOrEmpty("minecraft:enchantments").getIntOr("minecraft:sharpness", 0)).isEqualTo(5);

        assertThat(upgraded("""
                {id:"minecraft:leather_boots",count:1,components:{"minecraft:dyed_color":{rgb:16711680}}}""")
                .getIntOr("minecraft:dyed_color", 0)).isEqualTo(0xFF0000);
        // Items inside a shulker box are converted too.
        CompoundTag inside = upgraded("""
                {id:"minecraft:shulker_box",count:1,components:{"minecraft:container":[{slot:0,item:
                {id:"minecraft:diamond",count:32,components:{"minecraft:custom_name":'"Rock"'}}}]}}""")
                .getListOrEmpty("minecraft:container").getCompoundOrEmpty(0).getCompoundOrEmpty("item");
        assertThat(inside.getIntOr("count", 0)).isEqualTo(32);
        assertThat(inside.getCompoundOrEmpty("components").getStringOr("minecraft:custom_name", "")).isEqualTo("Rock");
    }

    @Test
    void itemsOfThisVersionAreNotTouched() throws Exception {
        CompoundTag stack = TagParser.parseCompoundFully(
                "{id:\"minecraft:diamond\",count:7,components:{\"minecraft:custom_name\":'\"quoted\"'}}");
        NbtUtils.addCurrentDataVersion(stack);
        assertThat(SavedItemData.currentFormat(stack)).isSameAs(stack);
    }

    @Test
    void textWrittenAsJsonInsideAStringIsTakenForAnOldFormat() {
        assertThat(quoted("{\"minecraft:custom_name\":\"\\\"Rock\\\"\"}")).isTrue();
        assertThat(quoted("{\"custom_name\":\"{\\\"text\\\":\\\"Rock\\\"}\"}")).isTrue();
        assertThat(quoted("{\"minecraft:lore\":[\"\\\"One\\\"\"]}")).isTrue();
        assertThat(quoted("{\"minecraft:custom_name\":\"Rock\"}")).isFalse();
        assertThat(quoted("{\"minecraft:custom_name\":{\"text\":\"Rock\"}}")).isFalse();
        assertThat(quoted("{\"minecraft:custom_name\":\"[Guard] Rock\"}")).isFalse();
        assertThat(quoted("{\"minecraft:custom_data\":{\"note\":\"{}\"}}")).isFalse();
    }

    private static boolean quoted(String components) {
        return SavedItemData.holdsQuotedText(JsonParser.parseString(components), false);
    }

    @Test
    void onlyUnquotedNamesAreTakenForAnOldTag() {
        assertThat(SavedItemData.looksLikeOldTag("{Damage:0,display:{color:16711680}}")).isTrue();
        assertThat(SavedItemData.looksLikeOldTag("{\"minecraft:enchantment\":{}}")).isFalse();
        assertThat(SavedItemData.looksLikeOldTag("{}")).isFalse();
        assertThat(SavedItemData.looksLikeOldTag("not data")).isFalse();
    }
}
