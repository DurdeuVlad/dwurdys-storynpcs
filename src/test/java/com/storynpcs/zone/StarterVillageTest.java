package com.storynpcs.zone;

import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** Larkhill is the example that owners copy, so it has to be right down to where everybody stands. */
class StarterVillageTest {

    private static final Path FOLDER = Path.of("src/main/resources/data/storynpcs/zones/starter_village");
    /** What somebody can stand in. */
    private static final List<String> FREE = List.of("air", "light", "short_grass", "fern", "poppy", "dandelion", "cornflower",
            "oxeye_daisy", "carpet", "wheat", "ladder", "_sign", "torch", "quest_location");

    private static ZoneFile zone;
    private static ZoneContents contents;
    private static DefinitionRegistry registry;

    @BeforeAll
    static void load() throws IOException {
        var parts = new ZoneFile.Parts();
        try (var files = Files.walk(FOLDER)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                String path = FOLDER.relativize(file).toString().replace('\\', '/');
                assertThat(ZoneFile.Parts.isWanted(path)).as(path).isTrue();
                assertThat(path).as("a name that works in a jar").matches("[a-z0-9_./-]+");
                parts.add(path, Files.readAllBytes(file));
            }
        }
        zone = ZoneFile.of("starter_village", parts);
        contents = ZoneContents.of(zone);
        registry = new DefinitionRegistry();
        var result = new YamlDefinitionLoader(registry).loadDirectory(FOLDER.resolve("definitions"));
        assertThat(result.getDiagnostics()).as(result.formatReport()).isEmpty();
    }

    private static List<Quest> quests() {
        List<Quest> quests = new ArrayList<>(registry.getAllQuests());
        quests.sort(Comparator.comparing(one -> one.getId().toString()));
        return quests;
    }

    @Test
    void eightQuestsLeadFromLevelOneToLevelTen() {
        List<Quest> quests = quests();
        assertThat(quests).hasSize(8);
        int points = 0;
        List<Integer> levels = new ArrayList<>();
        for (int i = 0; i < quests.size(); i++) {
            points += quests.get(i).getRewards().stream().filter(one -> one.getType() == QuestReward.Type.EXPERIENCE)
                    .mapToInt(QuestReward::getAmount).sum();
            levels.add(level(points));
            assertThat(quests.get(i).getPrerequisites()).as(quests.get(i).getTitle())
                    .isEqualTo(i == 0 ? List.of() : List.of(quests.get(i - 1).getId()));
        }
        assertThat(levels).containsExactly(2, 3, 4, 5, 6, 7, 8, 10);
    }

    /** As the game counts it: 7 points to level 1, two more for each level after that. */
    private static int level(int points) {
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

    private static void standsWell(String who, double x, double y, double z) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        String where = who + " at " + bx + " " + by + " " + bz;
        assertThat(isFree(bx, by, bz)).as(where + " stands in " + block(bx, by, bz)).isTrue();
        assertThat(isFree(bx, by + 1, bz)).as(where + " has the head in " + block(bx, by + 1, bz)).isTrue();
        assertThat(isFree(bx, by - 1, bz)).as(where + " stands on " + block(bx, by - 1, bz)).isFalse();
    }

    private static boolean isFree(int x, int y, int z) {
        String name = block(x, y, z);
        return FREE.stream().anyMatch(name::endsWith);
    }

    private static String block(int x, int y, int z) {
        Schematic blocks = zone.blocks();
        return blocks.palette().get(blocks.blocks()[(y * blocks.length() + z) * blocks.width() + x]).replaceFirst("\\[.*", "");
    }

    @Test
    void nothingIsMissingOrLeftOver() {
        Set<NamespacedId> placed = zone.manifest().people().stream().map(ZoneManifest.Person::npc).collect(Collectors.toSet());
        assertThat(placed).isEqualTo(registry.getAllNpcs().stream().map(one -> one.getId()).collect(Collectors.toSet()));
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

    @Test
    void placesThatQuestsAskForExist() {
        String blocks = contents.blockEntities().stream()
                .filter(one -> one.id().equals("storynpcs:" + BlockKind.QUEST_LOCATION.path()))
                .map(one -> one.data().getStringOr("Settings", "")).collect(Collectors.joining());
        Set<String> asked = new HashSet<>();
        quests().forEach(quest -> quest.getObjectives().stream().map(one -> one.getTarget())
                .filter(target -> target.startsWith("place:")).forEach(target -> asked.add(target.substring(6))));
        assertThat(asked).hasSize(2).allMatch(name -> blocks.contains("\"" + name + "\""));
    }

    /** Everything of the zone shares one namespace, so that a copy or a removal takes all of it. */
    @Test
    void copyHasNothingInCommonWithTheFirst() {
        ZoneContents copy = contents.renamed("second");
        assertThat(copy.definitions()).extracting(ZoneContents.Definition::text)
                .noneMatch(text -> text.contains("larkhill:")).noneMatch(text -> text.contains("\"place:larkhill_"));
    }
}
