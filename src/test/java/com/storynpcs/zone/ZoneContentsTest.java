package com.storynpcs.zone;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.schematic.Schematic;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A second copy of a zone must have nothing in common with the first one. */
class ZoneContentsTest {

    private static Schematic.BlockEntityRecord block(String kind, String settings) {
        CompoundTag data = new CompoundTag();
        data.putString("Settings", settings);
        return new Schematic.BlockEntityRecord(0, 0, 0, "storynpcs:" + kind, data);
    }

    private static ZoneContents contents(Map<String, String> files, Schematic.BlockEntityRecord... blocks) throws IOException {
        var parts = new ZoneFile.Parts();
        parts.add(ZoneFile.MANIFEST, ZoneFileTest.MANIFEST.getBytes(UTF_8));
        parts.add(ZoneFile.BLOCKS, ZoneFixtures.blocks(2, 2, 3, List.of(blocks)));
        for (var file : files.entrySet()) parts.add(file.getKey(), file.getValue().getBytes(UTF_8));
        return ZoneContents.of(ZoneFile.of("mill", parts));
    }

    @Test
    void copyIsIndependent() throws IOException {
        ZoneContents copy = contents(Map.of(
                "definitions/npcs/wat.yaml", "id: \"mill:wat\"\ndialogueId: \"mill:talk\"\nskinPainted: \"mill:wat\"\nholds: \"minecraft:stone\"\n",
                "definitions/dialogues/talk.yaml", "id: \"mill:talk\"\n",
                "definitions/npcs/zoe.yaml", "id: \"inn:wat\"\n",
                "definitions/quests/climb.yaml", "id: \"mill:climb\"\ntarget: \"place:top\"\n",
                "skins/mill/wat.png", "picture"),
                block("quest_location", "{\"name\":\"top\",\"quest\":\"mill:climb\"}")).renamed("second");
        assertThat(copy.definitions()).extracting(one -> one.id().toString())
                .containsExactlyInAnyOrder("second:wat", "second:inn_wat", "second:talk", "second:climb")
                .doesNotHaveDuplicates();
        assertThat(copy.definitions()).extracting(ZoneContents.Definition::text)
                .noneMatch(text -> text.contains("\"mill:") || text.contains("\"inn:"))
                .anyMatch(text -> text.contains("\"place:second_top\""))
                .anyMatch(text -> text.contains("\"minecraft:stone\""));
        assertThat(copy.skins().keySet()).hasSize(1).allMatch(id -> id.getNamespace().equals("second"));
        assertThat(copy.people().get(0).npc().getNamespace()).isEqualTo("second");
        assertThat(copy.blockEntities().get(0).data().getStringOr("Settings", ""))
                .contains("\"name\":\"second_top\"").contains("\"quest\":\"second:climb\"");
    }

    @Test
    void dungeonBringsItsBuilding() throws IOException {
        net.minecraft.SharedConstants.tryDetectVersion();
        var parts = new ZoneFile.Parts();
        parts.add(ZoneFile.MANIFEST, ZoneFileTest.MANIFEST.getBytes(UTF_8));
        parts.add(ZoneFile.BLOCKS, ZoneFixtures.blocks(2, 2, 3, List.of()));
        String folder = "definitions/dungeons/mill/";
        for (String path : List.of("definitions/dungeons/crypt.yaml", folder + "crypt.schem", folder + "crypt.nbt")) {
            assertThat(ZoneFile.Parts.isWanted(path)).as(path).isTrue();
        }
        assertThat(ZoneFile.Parts.isWanted("definitions/npcs/crypt.schem")).isFalse();
        parts.add("definitions/dungeons/crypt.yaml", "id: \"mill:crypt\"\n".getBytes(UTF_8));
        parts.add(folder + "crypt.schem", ZoneFixtures.blocks(2, 1, 1, List.of(block("quest_location", "{\"quest\":\"mill:crypt\"}"))));
        parts.add(folder + "crypt.nbt", new byte[] {1, 2, 3});
        ZoneContents contents = ZoneContents.of(ZoneFile.of("mill", parts));
        assertThat(contents.buildings()).hasSize(2);
        assertThat(contents.buildings().keySet()).extracting(one -> one.dungeon().toString()).containsOnly("mill:crypt");
        ZoneContents second = contents.renamed("second");
        assertThat(second.buildings().keySet()).extracting(one -> one.dungeon() + one.ending())
                .containsExactlyInAnyOrder("second:crypt.schem", "second:crypt.nbt");
        assertThat(second.buildingBlocks().findFirst().orElseThrow().blockEntities().getFirst().data().getStringOr("Settings", ""))
                .contains("second:crypt");

        parts.add(folder + "broken.schem", new byte[] {1, 2, 3});
        assertThatThrownBy(() -> ZoneContents.of(ZoneFile.of("mill", parts))).hasMessageContaining("broken.schem");
    }

    @Test
    void looksOfASiteGetTheNewNameToo() throws Exception {
        String path = "definitions/sites/mill/square/ruins.schem";
        assertThat(ZoneFile.Parts.isWanted(path)).isTrue();
        assertThat(ZoneFile.Parts.isWanted("definitions/sites/mill/square/world.schem")).isFalse();
        var parts = new ZoneFile.Parts();
        parts.add(ZoneFile.MANIFEST, ZoneFileTest.MANIFEST.getBytes(UTF_8));
        parts.add(ZoneFile.BLOCKS, ZoneFixtures.blocks(4, 2, 3, List.of()));
        parts.add("definitions/sites/square.yaml",
                "id: \"mill:square\"\nname: Square\narea: {x1: 0, y1: 0, z1: 0, x2: 1, y2: 0, z2: 0}\n".getBytes(UTF_8));
        parts.add(path, com.storynpcs.domain.schematic.SchematicWriter.toBytes(new Schematic("ruins", 2, 1, 1,
                List.of("minecraft:structure_void", "minecraft:furnace[facing=north,lit=false]"), new int[] {0, 1}, List.of(), List.of()), 3955));
        ZoneContents contents = ZoneContents.of(ZoneFile.of("mill", parts)).renamed("second");
        var look = new ZoneContents.LookFile(NamespacedId.of("second:square"), "ruins");
        assertThat(contents.looks()).containsOnlyKeys(look);
    }

    @Test
    void npcAndConversationOfTheSameNameStillFindEachOther() throws IOException {
        ZoneContents copy = contents(Map.of(
                "definitions/npcs/wat.yaml", "id: \"mill:wat\"\ndialogueId: \"mill:wat\"\n",
                "definitions/dialogues/wat.yaml", "id: \"mill:wat\"\n")).renamed("second");
        assertThat(copy.definitions()).extracting(one -> one.id().toString()).containsOnly("second:wat");
        assertThat(copy.people().get(0).npc()).isEqualTo(NamespacedId.of("second:wat"));
    }

    @Test
    void fileWithoutAnIdIsNamed() {
        assertThatThrownBy(() -> contents(Map.of("definitions/npcs/wat.yaml", "name: Wat")))
                .hasMessage("definitions/npcs/wat.yaml: it has no id");
        assertThatThrownBy(() -> contents(Map.of("definitions/wat.yaml", "id: mill:wat")))
                .hasMessageContaining("has to be in a folder");
    }

    /** The box of a Copy Block covers the same blocks of the zone after a turn. */
    @Test
    void boxesTurnWithTheZone() throws IOException {
        int width = 30, length = 20, size = 2, offX = 3, offZ = -4, boxW = 5, boxL = 7;
        for (int turns = 0; turns < 4; turns++) {
            ZoneFrame frame = new ZoneFrame(BlockPos.ZERO, turns, width, size, length);
            var settings = new ObjectMapper().readTree(contents(Map.of(), block("copy_block",
                    "{\"offsetX\":3,\"offsetZ\":-4,\"width\":5,\"length\":7}"))
                    .moved(frame, "minecraft:overworld", building -> null)
                    .blockEntities().get(0).data().getStringOr("Settings", ""));
            BlockPos block = frame.block(10, 0, 10);
            List<BlockPos> wanted = new ArrayList<>(), covered = new ArrayList<>();
            for (int x = 0; x < boxW; x++) {
                for (int z = 0; z < boxL; z++) wanted.add(frame.block(10 + offX + x, 0, 10 + offZ + z));
            }
            for (int x = 0; x < settings.get("width").asInt(); x++) {
                for (int z = 0; z < settings.get("length").asInt(); z++) {
                    covered.add(block.offset(settings.get("offsetX").asInt() + x, 0, settings.get("offsetZ").asInt() + z));
                }
            }
            assertThat(covered).as("%d turns", turns).containsExactlyInAnyOrderElementsOf(wanted);
        }
    }

    /** A place of a million blocks once kept the server busy for so long that it stopped itself. */
    @Test
    void aLargePlaceIsTurnedAtOnce() {
        int width = 128, height = 60, length = 120;
        int[] cells = new int[width * height * length];
        java.util.Arrays.setAll(cells, i -> i);
        var blocks = new Schematic("large", width, height, length, List.of("minecraft:stone"), cells, List.of(), List.of());
        int[] turned = org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(10),
                () -> ZoneContents.turnedCells(blocks, 1));
        // The north-west corner goes to the north-east, where one row is as long as the place was from north to south.
        assertThat(turned[length - 1]).isZero();
        assertThat(turned[0]).isEqualTo((length - 1) * width);
        assertThat(ZoneContents.turnedCells(new Schematic("back", length, height, width, List.of("minecraft:stone"), turned,
                List.of(), List.of()), 3)).isEqualTo(cells);
    }
}
