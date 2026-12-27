package com.storynpcs.zone;

import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** The zones of the mod are the examples that owners copy, so they have to be right down to where everybody stands. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class BundledZoneTest {

    /** What somebody can stand in. */
    private static final List<String> FREE = List.of("air", "light", "short_grass", "fern", "poppy", "dandelion", "cornflower",
            "oxeye_daisy", "carpet", "wheat", "ladder", "_sign", "torch", "quest_location");

    private final String name;
    private final Path folder;
    /** All ids of the zone are in this one, so that a copy or a removal takes all of it. */
    private final String namespace;
    protected ZoneFile zone;
    protected ZoneContents contents;
    protected DefinitionRegistry registry;

    BundledZoneTest(String name, String namespace) {
        this.name = name;
        this.folder = Path.of("src/main/resources/data/storynpcs/zones", name);
        this.namespace = namespace;
    }

    @BeforeAll
    void load() throws IOException {
        var parts = new ZoneFile.Parts();
        try (var files = Files.walk(folder)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                String path = folder.relativize(file).toString().replace('\\', '/');
                assertThat(ZoneFile.Parts.isWanted(path)).as(path).isTrue();
                assertThat(path).as("a name that works in a jar").matches("[a-z0-9_./-]+");
                parts.add(path, Files.readAllBytes(file));
            }
        }
        zone = ZoneFile.of(name, parts);
        contents = ZoneContents.of(zone);
        registry = new DefinitionRegistry();
        var result = new YamlDefinitionLoader(registry).loadDirectory(folder.resolve("definitions"));
        assertThat(result.getDiagnostics()).as(result.formatReport()).isEmpty();
    }

    protected List<Quest> quests() {
        List<Quest> quests = new ArrayList<>(registry.getAllQuests());
        quests.sort(Comparator.comparing(one -> one.getId().toString()));
        return quests;
    }

    /** As the game counts it: 7 points to level 1, two more for each level after that. */
    protected static int level(int points) {
        int level = 0;
        while (points >= 7 + 2 * level) points -= 7 + 2 * level++;
        return level;
    }

    @Test
    void everybodyStandsOnSomethingAndNotInAWall() {
        var arrival = zone.manifest().arrival();
        standsWell("arrival", arrival.x(), arrival.y(), arrival.z());
        for (ZoneManifest.Person one : zone.manifest().people()) standsWell(one.npc() + "", one.x(), one.y(), one.z());
        for (var npc : registry.getAllNpcs()) {
            if (npc.getAi() == null || npc.getAi().getWaypointPath() == null) continue;
            for (var point : npc.getAi().getWaypointPath().getWaypoints()) {
                standsWell(npc.getId() + " on the way", point.x(), point.y(), point.z());
            }
        }
        registry.getAllTransportLocations()
                .forEach(one -> standsWell(one.getId() + "", one.getX(), one.getY(), one.getZ()));
    }

    private void standsWell(String who, double x, double y, double z) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        String where = who + " at " + bx + " " + by + " " + bz;
        assertThat(isFree(bx, by, bz)).as(where + " stands in " + block(bx, by, bz)).isTrue();
        assertThat(isFree(bx, by + 1, bz)).as(where + " has the head in " + block(bx, by + 1, bz)).isTrue();
        assertThat(isFree(bx, by - 1, bz)).as(where + " stands on " + block(bx, by - 1, bz)).isFalse();
    }

    private boolean isFree(int x, int y, int z) {
        String name = block(x, y, z);
        return FREE.stream().anyMatch(name::endsWith);
    }

    protected String block(int x, int y, int z) {
        Schematic blocks = zone.blocks();
        return blocks.palette().get(blocks.blocks()[(y * blocks.length() + z) * blocks.width() + x]).replaceFirst("\\[.*", "");
    }

    @Test
    void nothingIsMissingOrLeftOver() {
        Set<NamespacedId> there = zone.manifest().people().stream().map(ZoneManifest.Person::npc).collect(Collectors.toSet());
        // World events bring their own.
        for (var event : registry.getAllEvents()) {
            for (var stage : event.getStages()) {
                stage.getCaravan().stream().filter(one -> one.getNamespace().equals(namespace)).forEach(there::add);
                stage.getEnemies().stream().map(one -> one.getId()).filter(one -> one.getNamespace().equals(namespace))
                        .forEach(there::add);
            }
        }
        assertThat(there).isEqualTo(registry.getAllNpcs().stream().map(one -> one.getId()).collect(Collectors.toSet()));
        Set<NamespacedId> worn = registry.getAllNpcs().stream().map(one -> one.getDisplay().getSkinPainted())
                .filter(one -> one != null && !one.isEmpty()).map(NamespacedId::of).collect(Collectors.toSet());
        assertThat(worn).isEqualTo(contents.skins().keySet());
        Set<NamespacedId> spoken = registry.getAllNpcs().stream().map(one -> one.getDialogueId())
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        assertThat(spoken).isEqualTo(registry.getAllDialogues().stream().map(one -> one.getId()).collect(Collectors.toSet()));
        for (var skin : contents.skins().values()) {
            assertThat(com.storynpcs.domain.skin.SkinPng.problem(skin)).isEmpty();
        }
    }

    /** Every name that stands anywhere is the name of something in this zone. */
    @Test
    void everythingThatIsNamedExists() {
        Set<String> ids = contents.definitions().stream().map(one -> one.id().toString()).collect(Collectors.toSet());
        Stream<String> texts = Stream.concat(contents.definitions().stream().map(one -> one.text()
                        .replaceAll("skinPainted.*", "").replaceAll("(?m)^\\s*#.*", "")),
                contents.blockEntities().stream().map(one -> one.data().getStringOr("Settings", "")));
        assertThat(texts.flatMap(text -> Pattern.compile(namespace + ":[a-z0-9_./-]+").matcher(text).results())
                .map(MatchResult::group)).isNotEmpty().allMatch(ids::contains);
    }

    /** The settings of all blocks of this kind, by where they are. */
    protected List<Schematic.BlockEntityRecord> blocks(BlockKind kind) {
        return contents.blockEntities().stream().filter(one -> one.id().equals("storynpcs:" + kind.path())).toList();
    }

    @Test
    void placesThatQuestsAskForExist() {
        String blocks = blocks(BlockKind.QUEST_LOCATION).stream().map(one -> one.data().getStringOr("Settings", ""))
                .collect(Collectors.joining());
        Set<String> asked = new HashSet<>();
        quests().forEach(quest -> quest.getObjectives().stream()
                .flatMap(one -> Stream.of(one.getTarget(), one.getDestination()))
                .filter(target -> target != null && target.startsWith("place:"))
                .forEach(target -> asked.add(target.substring(6))));
        assertThat(asked).isNotEmpty().allMatch(name -> blocks.contains("\"" + name + "\""));
        assertThat(blocks(BlockKind.QUEST_LOCATION)).hasSameSizeAs(asked);
    }

    @Test
    void copyHasNothingInCommonWithTheFirst() throws IOException {
        ZoneContents copy = contents.renamed("second");
        assertThat(copy.definitions()).extracting(ZoneContents.Definition::text)
                .noneMatch(text -> text.contains(namespace + ":")).noneMatch(text -> text.contains("\"place:" + namespace + "_"));
        assertThat(copy.blockEntities()).extracting(one -> one.data().getStringOr("Settings", ""))
                .noneMatch(text -> text.contains(namespace + ":"));
    }
}
