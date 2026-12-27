package com.storynpcs.command;

import com.storynpcs.command.DungeonPath.Places;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dungeon.Dungeon;
import com.storynpcs.domain.dungeon.DungeonRoom;
import com.storynpcs.domain.dungeon.DungeonSpot;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.region.RegionRule;
import com.storynpcs.domain.worldevent.EventPoint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DungeonPathTest {

    private static final Places IN_THE_BUILDING = new Places(new DungeonSpot(250.5, 65, 252.5, 90),
            new EventPoint(256, 66, 270), new RegionArea(248, 64, 248, 264, 69, 264));

    private static Dungeon change(Places places, String... steps) {
        Dungeon dungeon = new Dungeon(NamespacedId.of("storynpcs:crypt"), "Crypt");
        for (String step : steps) {
            String[] words = step.split(" ", 3);
            dungeon = switch (words[0]) {
                case "add" -> DungeonPath.add(dungeon, words[1], words[2], places);
                case "remove" -> DungeonPath.remove(dungeon, words[1]);
                default -> DungeonPath.set(dungeon, words[1], words[2], places);
            };
        }
        return dungeon;
    }

    @Test
    @DisplayName("A whole dungeon can be made with commands alone, in short words")
    void fromNothing() {
        Dungeon dungeon = change(IN_THE_BUILDING, "set arrival here", "add rooms defeat minecraft:zombie 5 minecraft:skeleton 2",
                "add rooms use looking tripwire_hook 2", "add rooms.2.opens marked", "add rooms hold 45 marked minecraft:husk 6",
                "add rooms reach marked", "set rooms.4.area 1 64 1 5 70 5", "set rooms.3.checkpoint here",
                "set rooms.1.enemies.2.count 9", "add difficulties hard", "set difficulties.2.afterPrevious true",
                "set difficulties.2.lives 3", "add rewards item emerald 5", "add rewards item storynpcs:coin 20", "set chest 256.5 65 261.5 180",
                "set chests 3", "add people storynpcs:keeper", "set rules.BUILD ALLOW", "add randomRewards experience 50");
        assertThat(dungeon.validate().getDiagnostics()).isEmpty();
        assertThat(dungeon.getArrival()).isEqualTo(IN_THE_BUILDING.here());
        assertThat(dungeon.getRooms()).extracting(DungeonRoom::getGoal).containsExactly(DungeonRoom.Goal.DEFEAT,
                DungeonRoom.Goal.USE, DungeonRoom.Goal.HOLD, DungeonRoom.Goal.REACH);
        assertThat(dungeon.getRooms().get(0).getEnemies()).extracting(squad -> squad.getCount() + " " + squad.getId())
                .containsExactly("5 minecraft:zombie", "9 minecraft:skeleton");
        DungeonRoom gate = dungeon.getRooms().get(1);
        assertThat(gate.getBlock()).isEqualTo(IN_THE_BUILDING.looking());
        assertThat(gate.getItem().itemId()).hasToString("minecraft:tripwire_hook");
        assertThat(gate.getItemCount()).isEqualTo(2);
        assertThat(gate.getOpens()).containsExactly(IN_THE_BUILDING.marked());
        assertThat(dungeon.getRooms().get(2).getSeconds()).isEqualTo(45);
        assertThat(dungeon.getRooms().get(2).getCheckpoint()).isEqualTo(IN_THE_BUILDING.here());
        assertThat(dungeon.getRooms().get(3).getArea()).isEqualTo(new RegionArea(1, 64, 1, 5, 70, 5));
        assertThat(dungeon.getDifficulties().get(dungeon.getDifficulties().size() - 1).shownName()).isEqualTo("Hard");
        assertThat(dungeon.getChest()).isEqualTo(new DungeonSpot(256.5, 65, 261.5, 180));
        assertThat(dungeon.getPeople().get(0).getAt()).isEqualTo(IN_THE_BUILDING.here());
        assertThat(dungeon.decision(RegionRule.BUILD)).isEqualTo(RegionRule.Decision.ALLOW);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "set arrival here|dungeon build", "add rooms use looking|look at a block", "add rooms reach marked|region wand",
            "set arrival somewhere|three numbers", "set rooms.1.area 1 2 3|six whole numbers", "add rooms dance|DANCE",
            "set rooms.9.seconds 5|9", "add difficulties Very|letters a to z", "set maxPlayers 0|maxPlayers"})
    @DisplayName("Who writes something wrong is told what is right")
    void mistakes(String step, String hint) {
        assertThatThrownBy(() -> change(Places.NONE, "add rooms survive 30", step)).isInstanceOf(IllegalArgumentException.class)
                .satisfies(error -> assertThat(error.getMessage()).containsIgnoringCase(hint));
    }

    @Test
    @DisplayName("Every value that is suggested can be used")
    void suggestions() {
        for (String path : new String[] {"rooms", "difficulties", "rewards", "difficulties.1.rewards"}) {
            for (String value : DungeonPath.suggestValues(path, true)) {
                // It has that difficulty already, and one word of a reward only begins it.
                if (value.equals("normal") || path.endsWith("rewards") && !value.contains(" ")) continue;
                Dungeon changed = change(IN_THE_BUILDING, "add " + path + " " + value);
                assertThat(changed.validate().hasErrors()).as(path + " " + value).isFalse();
            }
        }
        for (String path : new String[] {"arrival", "chest", "rooms.1.checkpoint", "rooms.1.area", "rooms.1.block"}) {
            assertThat(DungeonPath.suggestValues(path, false)).as(path).isNotEmpty();
        }
        assertThat(DungeonPath.suggest(change(Places.NONE, "add rooms survive 30"), "rooms.1.")).contains("rooms.1.goal");
    }
}
