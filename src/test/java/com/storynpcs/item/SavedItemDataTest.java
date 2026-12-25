package com.storynpcs.item;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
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
        CompoundTag stack = SavedItemData.currentFormat(TagParser.parseTag(item.path("tag").asText()));
        assertThat(stack.getString("id")).isEqualTo(item.path("itemId").asText());
        assertThat(stack.getInt("count")).isEqualTo(item.path("count").asInt());
        return stack.getCompound("components");
    }

    @Test
    void bankItemsFromMinecraft1201KeepTheirData() throws Exception {
        CompoundTag sword = converted(0);
        assertThat(sword.getString("minecraft:custom_name")).contains("Dawnbreaker").contains("gold");
        assertThat(sword.getInt("minecraft:damage")).isEqualTo(100);
        CompoundTag enchantments = sword.getCompound("minecraft:enchantments").getCompound("levels");
        assertThat(enchantments.getInt("minecraft:sharpness")).isEqualTo(5);
        assertThat(enchantments.getInt("minecraft:sweeping_edge")).isEqualTo(3);

        assertThat(converted(1).getCompound("minecraft:potion_contents").getString("potion"))
                .isEqualTo("minecraft:strong_healing");
        assertThat(converted(2).getCompound("minecraft:stored_enchantments").getCompound("levels")
                .getInt("minecraft:mending")).isEqualTo(1);
        assertThat(converted(3).getList("minecraft:container", Tag.TAG_COMPOUND).getCompound(0)
                .getCompound("item").getInt("count")).isEqualTo(32);
        // What another mod stored on a stack stays on it.
        assertThat(converted(4).getCompound("minecraft:custom_data").getCompound("somemod").getInt("energy"))
                .isEqualTo(500);
        assertThat(converted(6).getCompound("minecraft:dyed_color").getInt("rgb")).isEqualTo(0xFF0000);
    }

    @Test
    void currentStacksAreNotTouched() throws Exception {
        CompoundTag stack = TagParser.parseTag("{id:\"minecraft:diamond\",count:7,components:{\"minecraft:damage\":1}}");
        assertThat(SavedItemData.currentFormat(stack)).isSameAs(stack);
    }

    @Test
    void onlyUnquotedNamesAreTakenForAnOldTag() {
        assertThat(SavedItemData.looksLikeOldTag("{Damage:0,display:{color:16711680}}")).isTrue();
        assertThat(SavedItemData.looksLikeOldTag("{\"minecraft:enchantment\":{}}")).isFalse();
        assertThat(SavedItemData.looksLikeOldTag("{}")).isFalse();
        assertThat(SavedItemData.looksLikeOldTag("not data")).isFalse();
    }
}
