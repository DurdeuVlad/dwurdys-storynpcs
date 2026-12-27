package com.storynpcs.zone;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.domain.schematic.SchematicReader;
import com.storynpcs.domain.schematic.SchematicWriter;
import com.storynpcs.dungeon.DungeonBuildings;
import com.storynpcs.item.SavedItemData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Zones that were placed or saved on Minecraft 1.21.1, in a world that has moved here since. */
class OldZoneFilesTest {

    private static final int MINECRAFT_1_21_1 = 3955;
    private static final String CHEST = "Items:[{Slot:4b,id:\"minecraft:iron_sword\",count:1,"
            + "components:{\"minecraft:custom_name\":'{\"text\":\"Dawnbreaker\"}'}}]";
    private static final String SIGN = "front_text:{color:\"black\",has_glowing_text:0b,"
            + "messages:['\"Larkhill\"','\"\"','\"\"','\"\"']}";

    private static CompoundTag nbt(String text) throws Exception { return TagParser.parseCompoundFully(text); }

    @Test
    void landFromBeforeComesBackWithItsBlocksAndTheirContents() throws Exception {
        BlockPos chain = new BlockPos(1, 64, 1), chest = new BlockPos(2, 64, 1);
        CompoundTag old = nbt("{Palette:[{Name:\"minecraft:chain\",Properties:{axis:\"x\",waterlogged:\"false\"}},"
                + "{Name:\"minecraft:chest\"}],Places:[L;" + chain.asLong() + "L," + chest.asLong() + "L],Blocks:[I;0,1],"
                + "Contents:[{Pos:" + chest.asLong() + "L,Data:{id:\"minecraft:chest\",x:2,y:64,z:1," + CHEST + "}}]}");
        var file = new ByteArrayOutputStream();
        NbtIo.writeCompressed(old, file);
        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);

        BlockChanges changes = BlockChanges.fromBytes(file.toByteArray(), registries);

        assertThat(changes.get(chain).is(Blocks.IRON_CHAIN)).isTrue();
        assertThat(changes.get(chest).is(Blocks.CHEST)).isTrue();
        CompoundTag now = NbtIo.readCompressed(new ByteArrayInputStream(changes.toBytes()), NbtAccounter.unlimitedHeap());
        assertThat(SavedItemData.versionOf(now)).isGreaterThan(MINECRAFT_1_21_1);
        CompoundTag data = now.getListOrEmpty("Contents").getCompoundOrEmpty(0).getCompoundOrEmpty("Data");
        assertThat(nameOfFirstItem(data)).isEqualTo("Dawnbreaker");
        assertThat(data.getIntOr("x", 0)).isEqualTo(2);
    }

    @Test
    void buildingsSavedOn1211KeepSignsAndChests() throws Exception {
        Schematic old = new Schematic("old", 2, 1, 1, List.of("minecraft:chest", "minecraft:oak_sign"), new int[]{0, 1},
                List.of(new Schematic.BlockEntityRecord(0, 0, 0, "minecraft:chest", nbt("{" + CHEST + "}")),
                        new Schematic.BlockEntityRecord(1, 0, 0, "minecraft:sign", nbt("{" + SIGN + "}"))), List.of());

        var read = SchematicReader.read("old.schem", SchematicWriter.toBytes(old, MINECRAFT_1_21_1)).blockEntities();

        assertThat(nameOfFirstItem(read.get(0).data())).isEqualTo("Dawnbreaker");
        assertThat(read.get(0).data().contains("id")).isFalse();
        ListTag lines = read.get(1).data().getCompoundOrEmpty("front_text").getListOrEmpty("messages");
        assertThat(lines.getStringOr(0, "")).isEqualTo("Larkhill");
    }

    @Test
    void whatTheModItselfKeepsInBlocksIsLeftAlone() throws Exception {
        CompoundTag settings = nbt("{Settings:'{\"name\":\"top\"}'}");
        assertThat(SavedItemData.blockContents("storynpcs:quest_location", settings, MINECRAFT_1_21_1)).isEqualTo(settings);
    }

    @Test
    void animalsKeepTheirNames() throws Exception {
        CompoundTag cow = SavedItemData.entity(nbt("{id:\"minecraft:cow\",CustomName:'{\"text\":\"Bess\"}'}"), MINECRAFT_1_21_1);
        CompoundTag asObject = cow.getCompoundOrEmpty("CustomName");
        assertThat(asObject.isEmpty() ? cow.getStringOr("CustomName", "") : asObject.getStringOr("text", "")).isEqualTo("Bess");
    }

    /** A dungeon that an owner built with StoryNPCs 1.9.0 on a Minecraft 1.20.1 server. */
    @Test
    void dungeonFrom1201KeepsItsItems(@TempDir Path folder) throws Exception {
        var crypt = NamespacedId.of("storynpcs:sunken_crypt");
        var buildings = new DungeonBuildings(folder, null);
        for (String ending : List.of(DungeonBuildings.BLOCKS, DungeonBuildings.ENTITIES)) {
            Files.createDirectories(buildings.file(crypt, ending).getParent());
            try (var in = OldZoneFilesTest.class.getResourceAsStream("/fixtures/mc1.20.1/sunken_crypt" + ending)) {
                Files.write(buildings.file(crypt, ending), in.readAllBytes());
            }
        }
        for (int time = 0; time < 2; time++) {
            var building = buildings.read(crypt);
            CompoundTag chest = building.blocks().blockEntities().stream().filter(one -> one.id().equals("minecraft:chest"))
                    .findFirst().orElseThrow().data();
            assertThat(nameOfFirstItem(chest)).isEqualTo("Crypt Blade");
            assertThat(chest.toString()).contains("minecraft:strong_healing").contains("storynpcs_coins:55");
            String entities = WorldCopy.readEntities(building.entities()).toString();
            assertThat(entities).contains("minecraft:dyed_color").contains("minecraft:protection").contains("Crypt Guard")
                    .contains("id:\"minecraft:movement_speed\"");
            buildings.write(crypt, building); // and once more as a file of this Minecraft
        }
    }

    @Test
    void landFrom1201ComesBackComplete() throws Exception {
        CompoundTag old = nbt("{Palette:[{Name:\"minecraft:grass\"},{Name:\"minecraft:chest\"}],Places:[L;0L,1L],Blocks:[I;0,1],"
                + "Contents:[{Pos:1L,Data:{id:\"minecraft:chest\",x:0,y:1,z:0,Items:[{Slot:0b,id:\"minecraft:iron_sword\",Count:1b,"
                + "tag:{display:{Name:'{\"text\":\"Dawnbreaker\"}'}}}]}}]}");
        var file = new ByteArrayOutputStream();
        NbtIo.writeCompressed(old, file);
        BlockChanges changes = BlockChanges.fromBytes(file.toByteArray(),
                RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        assertThat(changes.get(BlockPos.of(0)).is(Blocks.SHORT_GRASS)).isTrue();
        CompoundTag now = NbtIo.readCompressed(new ByteArrayInputStream(changes.toBytes()), NbtAccounter.unlimitedHeap());
        assertThat(nameOfFirstItem(now.getListOrEmpty("Contents").getCompoundOrEmpty(0).getCompoundOrEmpty("Data")))
                .isEqualTo("Dawnbreaker");
    }

    private static String nameOfFirstItem(CompoundTag chest) {
        CompoundTag components = chest.getListOrEmpty("Items").getCompoundOrEmpty(0).getCompoundOrEmpty("components");
        CompoundTag name = components.getCompoundOrEmpty("minecraft:custom_name");
        return name.isEmpty() ? components.getStringOr("minecraft:custom_name", "") : name.getStringOr("text", "");
    }
}
