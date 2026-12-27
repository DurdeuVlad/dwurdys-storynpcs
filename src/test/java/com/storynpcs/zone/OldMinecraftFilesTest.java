package com.storynpcs.zone;

import static org.assertj.core.api.Assertions.assertThat;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.domain.schematic.SchematicReader;
import com.storynpcs.domain.schematic.SchematicWriter;
import com.storynpcs.dungeon.Building;
import com.storynpcs.dungeon.DungeonBuildings;
import com.storynpcs.migration.MinecraftUpgrade;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Buildings keep what is in them, also those that an older Minecraft wrote. */
class OldMinecraftFilesTest {

    private static final int MINECRAFT_1_16_5 = 2586;
    private static final int MINECRAFT_1_19_4 = 3337;
    private static final NamespacedId CRYPT = NamespacedId.of("storynpcs:sunken_crypt");

    /** A dungeon that an owner built with StoryNPCs 1.9.0 on a server of this Minecraft. */
    private static byte[] file(String ending) throws IOException {
        try (var in = OldMinecraftFilesTest.class.getResourceAsStream("/fixtures/mc1.20.1/sunken_crypt" + ending)) {
            return in.readAllBytes();
        }
    }

    private static CompoundTag tag(CompoundTag holder, String list, int index) {
        return holder.getList(list, Tag.TAG_COMPOUND).getCompound(index).getCompound("tag");
    }

    private static void assertIsComplete(Building crypt) throws IOException {
        CompoundTag chest = contents(crypt.blocks(), "minecraft:chest");
        CompoundTag sword = tag(chest, "Items", 0);
        assertThat(sword.getCompound("display").getString("Name")).contains("Crypt Blade");
        assertThat(sword.getList("Enchantments", Tag.TAG_COMPOUND).getCompound(0).getInt("lvl")).isEqualTo(2);
        assertThat(sword.getCompound("storynpcs:upgrade").getInt("level")).isEqualTo(3);
        assertThat(tag(chest, "Items", 1).getString("Potion")).isEqualTo("minecraft:strong_healing");
        assertThat(chest.contains("id")).isFalse();
        assertThat(contents(crypt.blocks(), "minecraft:sign").getCompound("front_text").toString()).contains("Beware");
        ListTag entities = WorldCopy.readEntities(crypt.entities());
        assertThat(entities).hasSize(2);
        CompoundTag stand = entities.stream().map(one -> ((CompoundTag) one).getCompound("nbt"))
                .filter(one -> one.getString("id").equals("minecraft:armor_stand")).findFirst().orElseThrow();
        assertThat(stand.getList("ArmorItems", Tag.TAG_COMPOUND).toString()).contains("color");
    }

    private static CompoundTag contents(Schematic blocks, String id) {
        return blocks.blockEntities().stream().filter(one -> one.id().equals(id)).findFirst().orElseThrow().data();
    }

    @Test
    void dungeonKeepsItsItems(@TempDir Path folder) throws IOException {
        var buildings = new DungeonBuildings(folder, null);
        for (String ending : List.of(DungeonBuildings.BLOCKS, DungeonBuildings.ENTITIES)) {
            Files.createDirectories(buildings.file(CRYPT, ending).getParent());
            Files.write(buildings.file(CRYPT, ending), file(ending));
        }
        assertIsComplete(buildings.read(CRYPT));
        // Saved here, it is a file of this Minecraft, which nothing converts a second time.
        buildings.write(CRYPT, buildings.read(CRYPT));
        assertIsComplete(buildings.read(CRYPT));
        assertThat(buildings.read(CRYPT).blocks().dataVersion()).isEqualTo(MinecraftUpgrade.currentVersion());
        // Only one of the two files comes back from the history.
        Files.write(buildings.file(CRYPT, DungeonBuildings.ENTITIES), file(DungeonBuildings.ENTITIES));
        assertIsComplete(buildings.read(CRYPT));
    }

    @Test
    void zoneKeepsItsItemsAndThoseOfItsDungeons() throws Exception {
        var parts = new ZoneFile.Parts();
        parts.add(ZoneFile.MANIFEST, ZoneFileTest.MANIFEST.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        parts.add(ZoneFile.BLOCKS, file(DungeonBuildings.BLOCKS));
        parts.add(ZoneFile.ENTITIES, file(DungeonBuildings.ENTITIES));
        for (String ending : List.of(DungeonBuildings.BLOCKS, DungeonBuildings.ENTITIES)) {
            parts.add(ZoneFile.DUNGEONS + "storynpcs/sunken_crypt" + ending, file(ending));
        }
        parts.add("definitions/dungeons/sunken_crypt.yaml", "id: \"storynpcs:sunken_crypt\"\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        ZoneFile zone = ZoneFile.of("crypt", parts);
        assertIsComplete(new Building(zone.blocks(), zone.entities()));

        var copied = ZoneContents.of(zone).renamed("second").buildings();
        var dungeon = NamespacedId.of("second:sunken_crypt");
        assertIsComplete(new Building(
                SchematicReader.read("copy", copied.get(new ZoneContents.BuildingFile(dungeon, DungeonBuildings.BLOCKS))),
                copied.get(new ZoneContents.BuildingFile(dungeon, DungeonBuildings.ENTITIES))));
    }

    @Test
    void blocksGetTheirNewNames() throws Exception {
        assertThat(MinecraftUpgrade.blockState("minecraft:grass_path", MINECRAFT_1_16_5)).isEqualTo("minecraft:dirt_path");
        String stairs = "minecraft:oak_stairs[facing=east,half=bottom,shape=straight,waterlogged=false]";
        assertThat(MinecraftUpgrade.blockState(stairs, MINECRAFT_1_16_5)).isEqualTo(stairs);
        assertThat(MinecraftUpgrade.blockState("storynpcs:mailbox[facing=east]", MINECRAFT_1_16_5))
                .isEqualTo("storynpcs:mailbox[facing=east]");

        // Both names cannot be in one file, but a palette with one name twice would lose a block when it is written.
        var both = new Schematic("meadow", 3, 1, 1, List.of("minecraft:grass_path", "minecraft:dirt_path", "minecraft:stone"),
                new int[]{0, 1, 2}, List.of(), List.of());
        Schematic read = SchematicReader.read("meadow", SchematicWriter.toBytes(both, MINECRAFT_1_16_5));
        assertThat(read.palette()).containsExactly("minecraft:dirt_path", "minecraft:stone");
        assertThat(read.blocks()).containsExactly(0, 0, 1);
    }

    @Test
    void filesOfThisMinecraftStayAsTheyAre() throws Exception {
        String chest = "{Items:[{Slot:0b,id:\"minecraft:diamond_sword\",Count:1b,tag:{Damage:3}}]}";
        var blocks = new Schematic("hut", 1, 1, 1, List.of("minecraft:chest[facing=north]"), new int[]{0},
                List.of(new Schematic.BlockEntityRecord(0, 0, 0, "minecraft:chest", TagParser.parseTag(chest))), List.of());
        for (int version : new int[]{0, MinecraftUpgrade.currentVersion(), MinecraftUpgrade.currentVersion() + 100}) {
            Schematic read = SchematicReader.read("hut", SchematicWriter.toBytes(blocks, version));
            assertThat(read.palette()).isEqualTo(blocks.palette());
            assertThat(contents(read, "minecraft:chest")).isEqualTo(TagParser.parseTag(chest));
        }
    }

    @Test
    void signsOfAnOlderMinecraftKeepTheirTextAndBlocksOfModsStayAsTheyAre() throws Exception {
        CompoundTag sign = MinecraftUpgrade.blockEntity("minecraft:sign",
                TagParser.parseTag("{Text1:'{\"text\":\"Beware\"}'}"), MINECRAFT_1_19_4);
        assertThat(sign.getCompound("front_text").toString()).contains("Beware");
        CompoundTag board = TagParser.parseTag("{Settings:\"{}\"}");
        assertThat(MinecraftUpgrade.blockEntity("storynpcs:quest_board", board, MINECRAFT_1_19_4)).isSameAs(board);
    }

    @Test
    void ageShowsInTheItems() throws Exception {
        for (var one : Map.of("{Items:[{id:\"minecraft:apple\",Count:3b}]}", true,
                "{Items:[{id:\"minecraft:apple\",count:3}]}", false,
                "{Items:[{id:\"minecraft:bundle\",count:1,components:{}},{id:\"minecraft:apple\",Count:3b}]}", false,
                "{Items:[]}", false).entrySet()) {
            assertThat(MinecraftUpgrade.holdsOldItems(TagParser.parseTag(one.getKey()))).as(one.getKey()).isEqualTo(one.getValue());
        }
    }

    /** What stood in the place of a zone comes back when the zone is removed. */
    @Test
    void landBelowAZoneKeepsItsItems() throws Exception {
        CompoundTag land = TagParser.parseTag("{Palette:[{Name:\"minecraft:grass\"},{Name:\"minecraft:chest\"}],"
                + "Places:[L;0L,1L],Blocks:[I;0,1],Contents:[{Pos:1L,Data:{id:\"minecraft:chest\",x:0,y:1,z:0,Items:[{Slot:0b,"
                + "id:\"minecraft:diamond_sword\",Count:1b,tag:{display:{Name:'{\"text\":\"Hidden\"}'}}}]}}]}");
        assertThat(BlockChanges.current(land.copy())).isEqualTo(land);
    }
}
