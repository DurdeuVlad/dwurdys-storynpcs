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
}
