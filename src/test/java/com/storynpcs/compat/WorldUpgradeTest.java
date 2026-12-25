package com.storynpcs.compat;

import com.mojang.datafixers.DSL;
import com.mojang.serialization.Dynamic;
import com.storynpcs.StoryNpcs;
import com.storynpcs.entity.WorldUpgradeEntities;
import com.storynpcs.item.SavedItemData;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    /**
     * Structure files of other mods are often this old, or carry no version at all (which
     * counts as 500). A wrong entry in the upgrade makes the first of them throw and the
     * next one wait forever, so each gets a time limit.
     */
    @Test
    void dataFromBefore113StillUpgrades() throws Exception {
        String zombie = "{id:\"minecraft:zombie\",HandItems:[{id:\"minecraft:diamond_sword\",Count:1b,"
                + "tag:{ench:[{id:16s,lvl:4s}]}},{}]}";
        String structure = "{size:[I;1,1,1],palette:[{Name:\"minecraft:air\"}],blocks:[],entities:[{nbt:" + zombie + "}]}";
        String chunk = "{Level:{xPos:0,zPos:0,Sections:[],Entities:[" + zombie + "],TileEntities:[]}}";
        for (int version : new int[] {500, 1343, 1459, 1460, 1469, 1470}) {
            upgradeInTime(References.STRUCTURE, structure, version);
            upgradeInTime(References.CHUNK, chunk, version);
            String upgraded = upgradeInTime(References.ENTITY, zombie, version).toString();
            // Version 500 still used the entity id "Zombie", so only later ones know this mob.
            if (version > 500) {
                assertTrue(upgraded.contains("mainhand"), "the zombie of version " + version + " keeps its sword: " + upgraded);
            }
            if (version == 1343) {
                assertTrue(upgraded.contains("minecraft:sharpness"), "the sword from 1.12.2 stays enchanted: " + upgraded);
            }
        }
    }

    /** Items that carry a saved mob or container inside them take a path of their own. */
    @Test
    void oldItemsKeepTheMobOrContainerInside() throws Exception {
        String egg = "{id:\"minecraft:spawn_egg\",Count:1b,tag:{EntityTag:{id:\"minecraft:zombie\",HandItems:["
                + "{id:\"minecraft:diamond_sword\",Count:1b,tag:{ench:[{id:16s,lvl:4s}]}},{}]}}}";
        String chest = "{id:\"minecraft:chest\",Count:1b,tag:{BlockEntityTag:{id:\"minecraft:chest\","
                + "Items:[{Slot:0b,id:\"minecraft:diamond\",Count:12b}]}}}";
        for (int version : new int[] {500, 1343, 1459, 1460, 1469, 1470}) {
            String newEgg = upgradeInTime(References.ITEM_STACK, egg, version).toString();
            String newChest = upgradeInTime(References.ITEM_STACK, chest, version).toString();
            if (version == 1343) {
                assertTrue(newEgg.contains("minecraft:sharpness"), "the mob in the spawn egg keeps its sword: " + newEgg);
                assertTrue(newChest.contains("minecraft:diamond") && newChest.contains("12"),
                        "the chest item keeps its content: " + newChest);
            }
        }
    }

    private static Tag upgradeInTime(DSL.TypeReference type, String saved, int version) throws Exception {
        CompoundTag tag = TagParser.parseCompoundFully(saved);
        return CompletableFuture.supplyAsync(() -> DataFixers.getDataFixer().update(type,
                new Dynamic<Tag>(NbtOps.INSTANCE, tag), version,
                SharedConstants.getCurrentVersion().dataVersion().version()).getValue())
                .get(30, TimeUnit.SECONDS);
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
