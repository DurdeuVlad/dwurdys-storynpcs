package com.storynpcs.compat;

import com.mojang.serialization.Dynamic;
import com.storynpcs.StoryNpcs;
import com.storynpcs.item.SavedItemData;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.Identifier;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Moving a world from Minecraft 1.21.1 keeps what stands beside an NPC and what the NPC carries")
class WorldUpgradeTest {

    private static final int DATA_VERSION_1_21_1 = 3955;

    @Test
    void everyEntityOfTheModIsKnownToTheUpgrade() {
        List<String> registered = BuiltInRegistries.ENTITY_TYPE.keySet().stream()
                .filter(id -> id.getNamespace().equals(StoryNpcs.MOD_ID)).map(Identifier::toString).sorted().toList();
        assertEquals(registered, WorldUpgradeIds.ENTITIES);
    }

    @Test
    void theZombieBesideAnNpcKeepsItsSwordAndName() throws Exception {
        String equipped = """
                CustomName:'"Zed"',HandItems:[{id:"minecraft:iron_sword",count:1,components:{"minecraft:damage":5}},{}],\
                ArmorItems:[{},{},{},{id:"minecraft:diamond_helmet",count:1}]""";
        CompoundTag chunk = TagParser.parseCompoundFully("{Position:[I;0,0],Entities:["
                + "{id:\"storynpcs:npc\"," + equipped + "},{id:\"minecraft:zombie\"," + equipped + "}]}");

        CompoundTag upgraded = (CompoundTag) DataFixers.getDataFixer().update(References.ENTITY_CHUNK,
                new Dynamic<>(NbtOps.INSTANCE, chunk), DATA_VERSION_1_21_1,
                SharedConstants.getCurrentVersion().dataVersion().version()).getValue();

        for (int i = 0; i < 2; i++) {
            CompoundTag entity = upgraded.getListOrEmpty("Entities").getCompoundOrEmpty(i);
            CompoundTag equipment = entity.getCompoundOrEmpty("equipment");
            assertEquals("Zed", entity.getStringOr("CustomName", ""));
            assertEquals("minecraft:iron_sword", equipment.getCompoundOrEmpty("mainhand").getStringOr("id", ""));
            assertEquals(5, equipment.getCompoundOrEmpty("mainhand").getCompoundOrEmpty("components")
                    .getIntOr("minecraft:damage", 0));
            assertEquals("minecraft:diamond_helmet", equipment.getCompoundOrEmpty("head").getStringOr("id", ""));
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
