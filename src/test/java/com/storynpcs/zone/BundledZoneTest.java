package com.storynpcs.zone;

import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.RankingSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dungeon.Dungeon;
import com.storynpcs.domain.dungeon.DungeonPerson;
import com.storynpcs.domain.dungeon.DungeonRoom;
import com.storynpcs.domain.dungeon.DungeonSpot;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.domain.schematic.SchematicReader;
import com.storynpcs.dungeon.DungeonBuildings;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import net.minecraft.SharedConstants;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
            "oxeye_daisy", "carpet", "wheat", "ladder", "_sign", "torch", "rail", "quest_location");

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
        SharedConstants.tryDetectVersion();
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

    /** The same for the dungeons, whose places count from the corner of the land and not from that of the building. */
    @Test
    void everybodyInADungeonStandsOnSomethingAndNotInAWall() throws Exception {
        for (Dungeon dungeon : registry.getAllDungeons()) {
            String name = dungeon.getId().getPath();
            assertThat(dungeon.validate().isValid()).as(name + " " + dungeon.validate()).isTrue();
            byte[] file = contents.buildings().get(new ZoneContents.BuildingFile(dungeon.getId(), DungeonBuildings.BLOCKS));
            assertThat(file).as("building of " + name).isNotNull();
            Schematic building = SchematicReader.read(name, file);
            Map<String, DungeonSpot> spots = new LinkedHashMap<>();
            spots.put("arrival", dungeon.getArrival());
            if (dungeon.getChest() != null) spots.put("chest", dungeon.getChest());
            for (DungeonPerson one : dungeon.getPeople()) spots.put(one.getNpc() + " " + one.getAt(), one.getAt());
            for (DungeonRoom room : dungeon.getRooms()) {
                if (room.getCheckpoint() != null) spots.put("back to " + room.getName(), room.getCheckpoint());
            }
            var corner = dungeon.getCorner();
            spots.forEach((who, spot) -> standsWell(building, name + ": " + who,
                    spot.x() - corner.x(), spot.y() - corner.y(), spot.z() - corner.z()));
        }
    }

    /** From the arrival to every room, to every checkpoint and to the chest, on foot and without a fall into the depths. */
    @Test
    void aDungeonCanBeWalkedFromTheDoorToTheChest() throws Exception {
        for (Dungeon dungeon : registry.getAllDungeons()) {
            String name = dungeon.getId().getPath();
            Schematic building = SchematicReader.read(name,
                    contents.buildings().get(new ZoneContents.BuildingFile(dungeon.getId(), DungeonBuildings.BLOCKS)));
            var corner = dungeon.getCorner();
            // What a finished room opens is no wall for the ones behind it.
            Set<List<Integer>> opened = new HashSet<>();
            for (DungeonRoom room : dungeon.getRooms()) {
                for (var box : room.getOpens()) {
                    for (int x = box.x1(); x <= box.x2(); x++) {
                        for (int y = box.y1(); y <= box.y2(); y++) {
                            for (int z = box.z1(); z <= box.z2(); z++) {
                                opened.add(List.of(x - (int) corner.x(), y - (int) corner.y(), z - (int) corner.z()));
                            }
                        }
                    }
                }
            }
            Set<List<Integer>> reached = walk(building, opened, at(dungeon.getArrival(), corner));
            for (DungeonRoom room : dungeon.getRooms()) {
                if (room.getArea() == null) continue;
                var area = room.getArea();
                assertThat(reached).as(name + ": the way to " + room.getName()).anyMatch(one ->
                        one.get(0) >= area.x1() - corner.x() && one.get(0) <= area.x2() - corner.x()
                                && one.get(1) >= area.y1() - corner.y() && one.get(1) <= area.y2() - corner.y()
                                && one.get(2) >= area.z1() - corner.z() && one.get(2) <= area.z2() - corner.z());
                if (room.getCheckpoint() != null) {
                    assertThat(reached).as(name + ": back to " + room.getName()).contains(at(room.getCheckpoint(), corner));
                }
            }
            if (dungeon.getChest() != null) assertThat(reached).as(name + ": the chest").contains(at(dungeon.getChest(), corner));
        }
    }

    private static List<Integer> at(DungeonSpot spot, EventPoint corner) {
        return List.of((int) Math.floor(spot.x() - corner.x()), (int) Math.floor(spot.y() - corner.y()),
                (int) Math.floor(spot.z() - corner.z()));
    }

    /** Every place that somebody on foot gets to: up one block, down three, never through lava. */
    private static Set<List<Integer>> walk(Schematic blocks, Set<List<Integer>> opened, List<Integer> from) {
        Set<List<Integer>> reached = new HashSet<>(Set.of(from));
        List<List<Integer>> open = new ArrayList<>(reached);
        while (!open.isEmpty()) {
            var here = open.remove(open.size() - 1);
            for (int[] step : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                for (int up = 1; up >= -3; up--) {
                    var there = List.of(here.get(0) + step[0], here.get(1) + up, here.get(2) + step[1]);
                    if (there.get(0) < 0 || there.get(0) >= blocks.width() || there.get(1) < 1 || there.get(1) >= blocks.height() - 1
                            || there.get(2) < 0 || there.get(2) >= blocks.length()) continue;
                    if (passable(blocks, opened, there, 0) && passable(blocks, opened, there, 1)
                            && !passable(blocks, opened, there, -1)
                            && !block(blocks, there.get(0), there.get(1) - 1, there.get(2)).endsWith("lava")) {
                        if (reached.add(there)) open.add(there);
                        break;
                    }
                }
            }
        }
        return reached;
    }

    private static boolean passable(Schematic blocks, Set<List<Integer>> opened, List<Integer> place, int up) {
        var one = List.of(place.get(0), place.get(1) + up, place.get(2));
        return opened.contains(one) || isFree(blocks, one.get(0), one.get(1), one.get(2));
    }

    private void standsWell(String who, double x, double y, double z) { standsWell(zone.blocks(), who, x, y, z); }

    private static void standsWell(Schematic blocks, String who, double x, double y, double z) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        String where = who + " at " + bx + " " + by + " " + bz;
        assertThat(isFree(blocks, bx, by, bz)).as(where + " stands in " + block(blocks, bx, by, bz)).isTrue();
        assertThat(isFree(blocks, bx, by + 1, bz)).as(where + " has the head in " + block(blocks, bx, by + 1, bz)).isTrue();
        assertThat(isFree(blocks, bx, by - 1, bz)).as(where + " stands on " + block(blocks, bx, by - 1, bz)).isFalse();
    }

    private static boolean isFree(Schematic blocks, int x, int y, int z) {
        String name = block(blocks, x, y, z);
        return FREE.stream().anyMatch(name::endsWith);
    }

    protected String block(int x, int y, int z) { return block(zone.blocks(), x, y, z); }

    private static String block(Schematic blocks, int x, int y, int z) {
        return state(blocks, x, y, z).replaceFirst("\\[.*", "");
    }

    private static String state(Schematic blocks, int x, int y, int z) {
        return blocks.palette().get(blocks.blocks()[(y * blocks.length() + z) * blocks.width() + x]);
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
        // So do dungeons.
        for (Dungeon dungeon : registry.getAllDungeons()) {
            dungeon.getPeople().forEach(one -> there.add(one.getNpc()));
            dungeon.getRooms().stream().flatMap(room -> room.getEnemies().stream()).map(one -> one.getId())
                    .filter(one -> one.getNamespace().equals(namespace)).forEach(there::add);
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
        assertThat(asked).allMatch(name -> blocks.contains("\"" + name + "\""));
        assertThat(blocks(BlockKind.QUEST_LOCATION)).hasSameSizeAs(asked);
    }

    /** Somebody has to give each quest, and nobody can take one before its time. */
    protected void conversationsOfferEachQuestWhenItIsOpen() {
        for (Quest quest : quests()) {
            List<List<DialogueCondition>> ways = new ArrayList<>();
            for (var dialogue : registry.getAllDialogues()) {
                for (var offer : dialogue.getNodes().values()) {
                    if (offer.getOptions().stream().flatMap(option -> option.getActions().stream())
                            .noneMatch(action -> action.getType() == DialogueAction.Type.START_QUEST
                                    && quest.getId().toString().equals(action.getTarget()))) continue;
                    dialogue.getNodes().values().stream().flatMap(node -> node.getOptions().stream())
                            .filter(option -> offer.getId().equals(option.getTargetNodeId()))
                            .forEach(option -> ways.add(option.getConditions()));
                }
            }
            assertThat(ways).as(quest.getTitle()).hasSize(1);
            assertThat(ways.getFirst()).as(quest.getTitle()).anyMatch(one -> "NOT_STARTED".equals(one.getValue())
                    && quest.getId().toString().equals(one.getTarget()));
            assertThat(ways.getFirst().stream().filter(one -> "COMPLETED".equals(one.getValue()))
                    .map(DialogueCondition::getTarget)).as(quest.getTitle())
                    .containsExactlyElementsOf(quest.getPrerequisites().stream().map(NamespacedId::toString).toList());
        }
    }

    /** The boards of this zone. Each needs its whole face, and nothing in front of the wall may be in the way. */
    protected List<RankingSettings> rankingsWithRoom() {
        List<RankingSettings> boards = new ArrayList<>();
        for (var one : blocks(BlockKind.RANKING_BOARD)) {
            var settings = (RankingSettings) BlockKind.RANKING_BOARD.read(one.data().getStringOr("Settings", ""));
            assertThat(settings.isIncomplete()).isFalse();
            // A board that looks east or west is wide from north to south.
            String state = state(zone.blocks(), one.x(), one.y(), one.z());
            boolean alongZ = state.contains("facing=east") || state.contains("facing=west");
            int size = settings.getSize().blocks();
            for (int side = -(size / 2); side <= size / 2; side++) {
                for (int up = 0; up < size; up++) {
                    if (side == 0 && up == 0) continue;
                    int x = one.x() + (alongZ ? 0 : side), y = one.y() + up, z = one.z() + (alongZ ? side : 0);
                    assertThat(block(x, y, z)).as(x + " " + y + " " + z).isIn("minecraft:air", "minecraft:light");
                }
            }
            boards.add(settings);
        }
        return boards;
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
