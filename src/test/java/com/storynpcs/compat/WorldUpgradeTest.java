package com.storynpcs.compat;

import com.mojang.serialization.Dynamic;
import com.storynpcs.StoryNpcs;
import com.storynpcs.entity.WorldUpgradeEntities;
import com.storynpcs.item.SavedItemData;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Moving a world from an older Minecraft keeps what stands beside an NPC and what the NPC carries")
class WorldUpgradeTest {

    private static final int DATA_VERSION_1_20_1 = 3465;
    private static final int DATA_VERSION_1_21_1 = 3955;

    @Test
    void everyEntityOfTheModIsKnownToTheUpgrade() {
        List<String> registered = BuiltInRegistries.ENTITY_TYPE.keySet().stream()
                .filter(id -> id.getNamespace().equals(StoryNpcs.MOD_ID)).map(Identifier::toString).sorted().toList();
        assertEquals(registered, WorldUpgradeEntities.IDS.stream().sorted().toList());
    }

    @Test
    void mobsFrom1211KeepTheirGearAndName() throws Exception {
        assertGearSurvives(DATA_VERSION_1_21_1, """
                CustomName:'"Zed"',HandItems:[{id:"minecraft:iron_sword",count:1,components:{"minecraft:damage":5,\
                "minecraft:enchantments":{levels:{"minecraft:sharpness":4}}}},{}],\
                ArmorItems:[{},{},{},{id:"minecraft:diamond_helmet",count:1}]""");
    }

    @Test
    void mobsFrom1201KeepTheirGearAndName() throws Exception {
        assertGearSurvives(DATA_VERSION_1_20_1, """
                CustomName:'{"text":"Zed"}',HandItems:[{id:"minecraft:iron_sword",Count:1b,tag:{Damage:5,\
                Enchantments:[{id:"minecraft:sharpness",lvl:4s}]}},{}],\
                ArmorItems:[{},{},{},{id:"minecraft:diamond_helmet",Count:1b}]""");
    }

    /** Upgrades a chunk that holds a zombie and one of our entities, for each of our entities. */
    private static void assertGearSurvives(int fromVersion, String equipped) throws Exception {
        for (String id : WorldUpgradeEntities.IDS) {
            CompoundTag chunk = TagParser.parseCompoundFully("{Position:[I;0,0],Entities:["
                    + "{id:\"" + id + "\"," + equipped + "},{id:\"minecraft:zombie\"," + equipped + "}]}");

            CompoundTag upgraded = (CompoundTag) DataFixers.getDataFixer().update(References.ENTITY_CHUNK,
                    new Dynamic<>(NbtOps.INSTANCE, chunk), fromVersion,
                    SharedConstants.getCurrentVersion().dataVersion().version()).getValue();

            for (int i = 0; i < 2; i++) {
                CompoundTag entity = upgraded.getListOrEmpty("Entities").getCompoundOrEmpty(i);
                String who = entity.getStringOr("id", "") + " in a chunk with " + id;
                CompoundTag equipment = entity.getCompoundOrEmpty("equipment");
                CompoundTag sword = equipment.getCompoundOrEmpty("mainhand");
                CompoundTag swordData = sword.getCompoundOrEmpty("components");
                assertEquals("Zed", entity.read("CustomName", ComponentSerialization.CODEC).orElseThrow().getString(), who);
                assertEquals("minecraft:iron_sword", sword.getStringOr("id", ""), who);
                assertEquals(5, swordData.getIntOr("minecraft:damage", 0), who);
                assertEquals(4, swordData.getCompoundOrEmpty("minecraft:enchantments")
                        .getIntOr("minecraft:sharpness", 0), who + ": " + swordData);
                assertEquals("minecraft:diamond_helmet", equipment.getCompoundOrEmpty("head").getStringOr("id", ""), who);
            }
        }
    }

    @Test
    void shopsQuestsAndSchematicsFindRenamedItemsAndBlocks() {
        assertEquals(Items.IRON_CHAIN, SavedItemData.item(Identifier.parse("minecraft:chain")).orElseThrow());
        assertEquals("minecraft:iron_chain", SavedItemData.blockName("minecraft:chain"));
        assertEquals("minecraft:short_grass", SavedItemData.blockName("minecraft:grass"));
        assertEquals("minecraft:stone", SavedItemData.blockName("minecraft:stone"));
        assertEquals("othermod:lamp", SavedItemData.blockName("othermod:lamp"));
    }
}
