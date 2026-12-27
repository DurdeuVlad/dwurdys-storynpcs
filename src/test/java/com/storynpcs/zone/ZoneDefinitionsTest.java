package com.storynpcs.zone;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.skin.SkinPng;
import com.storynpcs.domain.skin.SkinStore;
import com.storynpcs.history.FileHistory;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assumptions.assumeThat;

/** Files of a zone go into the world as a whole and leave it as a whole. */
class ZoneDefinitionsTest {

    @TempDir Path world;
    private Path root;
    private YamlDefinitionLoader loader;
    private FileHistory history;
    private ZoneDefinitions definitions;

    @BeforeEach
    void emptyWorld() throws IOException {
        root = Files.createDirectories(world.resolve("definitions"));
        history = new FileHistory(world.resolve("history"), root);
        reload();
    }

    private void reload() throws IOException {
        loader = new YamlDefinitionLoader(new DefinitionRegistry());
        ValidationResult result = loader.loadDirectory(root);
        assertThat(result.isValid()).as(result.formatReport()).isTrue();
        SkinStore skins = new SkinStore(root);
        skins.refresh();
        definitions = new ZoneDefinitions(root, loader, skins, history);
    }

    private static ZoneContents contents(String dialogue) {
        return new ZoneContents(List.of(
                new ZoneContents.Definition("npcs", NamespacedId.of("mill:wat"),
                        "id: \"mill:wat\"\ndisplay: { name: \"Wat\" }\ndialogueId: \"" + dialogue + "\"\n"),
                new ZoneContents.Definition("dialogues", NamespacedId.of("mill:talk"), """
                        # Hello
                        id: "mill:talk"
                        title: "Wat"
                        entryNodeId: "a"
                        nodes: { a: { id: "a", text: "Hello" } }
                        """)), Map.of(NamespacedId.of("mill:wat"), SkinPng.encode(64, new int[64 * 64]),
                NamespacedId.of("mill:cat"), SkinPng.encode(64, new int[64 * 64])), Map.of(), Map.of(), List.of(), List.of());
    }

    private List<String> install(ZoneContents contents) throws IOException {
        ValidationResult result = ValidationResult.valid();
        List<String> files = definitions.install(definitions.missing(contents), "Vera", result);
        assertThat(result.isValid()).as(result.formatReport()).isTrue();
        reload();
        return files;
    }

    private long filesLeft() throws IOException {
        try (var all = Files.walk(root)) {
            return all.filter(Files::isRegularFile).count();
        }
    }

    @Test
    void comeAndGo() throws IOException {
        List<String> files = install(contents("mill:talk"));
        assertThat(files).hasSize(4);
        assertThat(filesLeft()).isEqualTo(4);
        assertThat(definitions.clashes(contents("mill:talk"))).isFalse();
        assertThat(definitions.missing(contents("mill:talk"))).isEmpty();
        assertThat(definitions.uninstall(files, "Vera")).isTrue();
        assertThat(filesLeft()).isZero();
        assertThat(root.resolve("skins")).isEmptyDirectory();
        assertThat(history.entries()).hasSize(4).allMatch(FileHistory.Entry::isDeleted);
    }

    @Test
    void anotherWatIsAClash() throws IOException {
        Files.createDirectories(root.resolve("npcs"));
        Files.writeString(root.resolve("npcs/somebody.yaml"), "id: \"mill:wat\"\ndisplay: { name: \"Watson\" }\n", UTF_8);
        reload();
        assertThat(definitions.clashes(contents("mill:talk"))).isTrue();
        assertThat(definitions.clashes(contents("mill:talk").renamed("second"))).isFalse();
    }

    @Test
    void buildingOfADungeonComesAndGoes() throws IOException {
        var building = new ZoneContents.BuildingFile(NamespacedId.of("mill:crypt"), ".schem");
        String crypt = "id: \"mill:crypt\"\nname: \"Crypt\"\ndifficulties: [{key: normal}]\n";
        ZoneContents contents = new ZoneContents(List.of(new ZoneContents.Definition("dungeons", building.dungeon(), crypt)),
                Map.of(), Map.of(building, new byte[] {1, 2}), Map.of(), List.of(), List.of());
        List<String> files = install(contents);
        assertThat(files).contains("dungeons/mill/crypt.schem");
        assertThat(definitions.clashes(contents)).isFalse();
        assertThat(definitions.missing(contents)).isEmpty();
        assertThat(definitions.clashes(new ZoneContents(contents.definitions(), Map.of(), Map.of(building, new byte[] {3}), Map.of(),
                List.of(), List.of()))).as("another building under the same name").isTrue();
        assertThat(definitions.uninstall(files, "Vera")).isTrue();
        assertThat(filesLeft()).isZero();
    }

    @Test
    void looksOfASiteComeAndGo() throws IOException {
        var look = new ZoneContents.LookFile(NamespacedId.of("mill:square"), "ruins");
        String site = "id: \"mill:square\"\nname: Square\narea: {x1: 0, y1: 0, z1: 0, x2: 1, y2: 1, z2: 1}\nlooks: [{key: ruins}]\n";
        ZoneContents contents = new ZoneContents(List.of(new ZoneContents.Definition("sites", look.site(), site)),
                Map.of(), Map.of(), Map.of(look, new byte[] {1, 2}), List.of(), List.of());
        List<String> files = install(contents);
        assertThat(files).contains("sites/mill/square/ruins.schem");
        assertThat(definitions.clashes(contents)).isFalse();
        assertThat(definitions.missing(contents)).isEmpty();
        assertThat(definitions.clashes(new ZoneContents(contents.definitions(), Map.of(), Map.of(), Map.of(look, new byte[] {3}),
                List.of(), List.of()))).as("another look under the same name").isTrue();
        assertThat(definitions.uninstall(files, "Vera")).isTrue();
        assertThat(filesLeft()).isZero();
    }

    /** The world folder of a dedicated server is "./world". */
    @Test
    void buildingOfADungeonComesToAServer() throws IOException {
        Path here = Path.of("").toAbsolutePath();
        assumeThat(here.getRoot()).isEqualTo(root.getRoot());
        root = Path.of(".").resolve(here.relativize(root));
        reload();
        buildingOfADungeonComesAndGoes();
    }

    @Test
    void brokenZoneLeavesNothingBehind() throws IOException {
        ValidationResult result = ValidationResult.valid();
        assertThat(definitions.install(definitions.missing(contents("mill:nothing")), "Vera", result)).isEmpty();
        assertThat(result.isValid()).isFalse();
        assertThat(filesLeft()).isZero();
    }

    @Test
    void whatOthersNeedStays() throws IOException {
        List<String> files = install(contents("mill:talk"));
        Files.writeString(root.resolve("npcs/mine.yaml"),
                "id: \"my:npc\"\ndisplay: { name: \"Mine\" }\ndialogueId: \"mill:talk\"\n", UTF_8);
        reload();
        assertThat(definitions.uninstall(files, "Vera")).isFalse();
        assertThat(filesLeft()).isEqualTo(5);
    }

    @Test
    void pathOutsideTheWorldIsNeverDeleted() throws IOException {
        Path precious = Files.writeString(world.resolve("level.dat"), "world");
        assertThat(definitions.uninstall(List.of("../level.dat"), "Vera")).isTrue();
        assertThat(precious).exists();
    }

    @Test
    void placedZonesAreRememberedAndAnUnreadableOneIsKept() throws IOException {
        Path dir = world.resolve("zones");
        var zone = new PlacedZone(1, "mill", "mill", "Mill", PlacedZone.Phase.BUILDING, "minecraft:overworld", 1, 2, 3, 1,
                4, 5, 6, 7, new ZoneManifest.Spot(1, 2, 3, 90), List.of("npcs/a.yaml"), List.of(NamespacedId.of("mill:wat")));
        new PlacedZones(dir).save(zone);
        Files.writeString(dir.resolve("broken.json"), "{");
        PlacedZones again = new PlacedZones(dir);
        assertThat(again.all()).containsExactly(zone);
        assertThat(again.isTaken("broken")).isTrue();
        again.delete(zone);
        assertThat(new PlacedZones(dir).all()).isEmpty();
        assertThat(dir.resolve("broken.json")).exists();
    }
}
