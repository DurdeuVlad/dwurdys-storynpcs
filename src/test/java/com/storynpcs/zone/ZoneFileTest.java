package com.storynpcs.zone;

import com.storynpcs.domain.common.NamespacedId;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A zone comes back out of its zip as it went in, and a zip from a stranger cannot do harm. */
class ZoneFileTest {

    static final String MANIFEST = """
            formatVersion: 1
            title: "Mill"
            ground: 0
            blend: 4
            arrival: { x: 0.5, y: 1, z: 0.5, yaw: 90 }
            people:
              - { npc: "mill:wat", x: 1.5, y: 1, z: 0.5, yaw: 180 }
            """;

    private static byte[] blocks() throws IOException {
        return ZoneFixtures.blocks(2, 2, 3, List.of());
    }

    private static byte[] zip(Map<String, byte[]> files) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new ZipOutputStream(bytes)) {
            for (var file : files.entrySet()) {
                out.putNextEntry(new ZipEntry(file.getKey()));
                out.write(file.getValue());
                out.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private static Map<String, byte[]> files(String prefix) throws IOException {
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put(prefix + "definitions/npcs/wat.yaml", "id: mill:wat".getBytes(UTF_8));
        files.put(prefix + "zone.yaml", MANIFEST.getBytes(UTF_8));
        files.put(prefix + "blocks.schem", blocks());
        files.put(prefix + "skins/mill/wat.png", new byte[]{1, 2});
        return files;
    }

    @Test
    void savedZoneComesBackTheSame() throws IOException {
        var person = new ZoneManifest.Person(NamespacedId.of("mill:wat"), 1.5, 1, 0.5, 180);
        var manifest = new ZoneManifest(1, "Mill", "Grinds", "Somebody", 0, 4,
                new ZoneManifest.Spot(0.5, 1, 0.5, 90), List.of(person));
        byte[] zip = ZoneFile.toZip(manifest, blocks(), new byte[]{9}, Map.of("definitions/npcs/wat.yaml", "id: mill:wat".getBytes(UTF_8)));
        ZoneFile zone = ZoneFile.fromZip("mill", zip);
        assertThat(zone.manifest()).isEqualTo(manifest);
        assertThat(zone.blocks().width()).isEqualTo(2);
        assertThat(zone.blocks().length()).isEqualTo(3);
        assertThat(zone.entities()).containsExactly(9);
        assertThat(zone.files().keySet()).containsExactly("definitions/npcs/wat.yaml");
        assertThat(zone.shownName()).isEqualTo("Mill");
    }

    @Test
    void zipWithAFolderAroundEverythingWorksToo() throws IOException {
        for (String prefix : List.of("", "mill/", "My Mill (1)/")) {
            ZoneFile zone = ZoneFile.fromZip("mill", zip(files(prefix)));
            assertThat(zone.files().keySet()).as(prefix)
                    .containsExactly("definitions/npcs/wat.yaml", "skins/mill/wat.png");
        }
    }

    @Test
    void whatDoesNotBelongInAZoneIsLeftOut() throws IOException {
        Map<String, byte[]> files = files("");
        files.put("__MACOSX/definitions/npcs/._wat.yaml", new byte[]{0});
        files.put("definitions/../../../ops.json", new byte[]{0});
        files.put("definitions/npcs/../../../../evil.yaml", new byte[]{0});
        files.put("skins/../../evil.png", new byte[]{0});
        files.put("definitions/npcs/run.exe", new byte[]{0});
        files.put("/definitions/npcs/root.yaml", new byte[]{0});
        files.put("C:\\definitions\\npcs\\c.yaml", new byte[]{0});
        assertThat(ZoneFile.fromZip("mill", zip(files)).files().keySet())
                .containsExactly("definitions/npcs/wat.yaml", "skins/mill/wat.png");
    }

    @Test
    void whatIsMissingOrWrongIsNamed() throws IOException {
        Map<String, byte[]> files = files("");
        files.remove("blocks.schem");
        assertThatThrownBy(() -> ZoneFile.fromZip("mill", zip(files))).hasMessage("blocks.schem is missing");
        Map<String, byte[]> noManifest = files("");
        noManifest.remove("zone.yaml");
        assertThatThrownBy(() -> ZoneFile.fromZip("mill", zip(noManifest))).hasMessage("zone.yaml is missing");
        for (var wrong : Map.of("ground: 0", "ground: 7", "blend: 4", "blend: 99", "formatVersion: 1", "formatVersion: 2",
                "arrival: {", "departure: {").entrySet()) {
            Map<String, byte[]> changed = files("");
            changed.put("zone.yaml", MANIFEST.replace(wrong.getKey(), wrong.getValue()).getBytes(UTF_8));
            assertThatThrownBy(() -> ZoneFile.fromZip("mill", zip(changed))).as(wrong.getValue())
                    .isInstanceOf(IOException.class).hasMessageStartingWith("zone.yaml: ")
                    .hasMessageNotContaining("\n");
        }
        assertThatThrownBy(() -> ZoneFile.fromZip("mill", new byte[]{1, 2, 3})).isInstanceOf(IOException.class);
    }

    @Test
    void anEndlessFileIsNotUnpacked() throws IOException {
        Map<String, byte[]> files = files("");
        files.put("skins/a/huge.png", new byte[65 * 1024 * 1024]);
        assertThatThrownBy(() -> ZoneFile.fromZip("mill", zip(files))).hasMessage("the zone is too large");
    }
}
