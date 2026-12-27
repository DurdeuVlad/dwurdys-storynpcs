package com.storynpcs.domain.dungeon;

import com.storynpcs.domain.board.BoardReset;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.region.RegionRule;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.worldevent.EventSquad;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DungeonTest {

    private static final RegionArea HALL = new RegionArea(0, 64, 0, 10, 70, 10);

    private static Dungeon dungeon() { return new Dungeon(NamespacedId.of("storynpcs:crypt"), "Crypt"); }

    private static DungeonRoom room(DungeonRoom.Goal goal) {
        DungeonRoom room = new DungeonRoom();
        room.setGoal(goal);
        return room;
    }

    private static void refused(String code, Consumer<Dungeon> change) {
        Dungeon dungeon = dungeon();
        change.accept(dungeon);
        assertThat(dungeon.validate().getErrors()).extracting(error -> error.code()).containsExactly(code);
    }

    @Test
    @DisplayName("A new one is right, and each mistake is named")
    void mistakes() {
        assertThat(dungeon().validate().getDiagnostics()).isEmpty();
        refused("DUNGEON_WITHOUT_NAME", one -> one.setName(" "));
        refused("DUNGEON_PLAYERS_REVERSED", one -> one.setMinPlayers(6));
        refused("DUNGEON_BAD_RESET", one -> one.setReset(BoardReset.HOURS));
        refused("DUNGEON_BAD_ROOM", one -> one.setRooms(List.of(room(DungeonRoom.Goal.REACH))));
        refused("DUNGEON_BAD_PERSON", one -> one.setPeople(List.of(new DungeonPerson())));
        refused("DUNGEON_WITHOUT_DIFFICULTY", one -> one.setDifficulties(List.of()));
        refused("DUNGEON_SAME_DIFFICULTY", one -> one.getDifficulties().add(new DungeonDifficulty("normal", "Again")));
        refused("DUNGEON_NOTHING_BEFORE", one -> one.getDifficulties().getFirst().setAfterPrevious(true));
        refused("DUNGEON_BAD_REWARD", one -> one.setRewards(List.of(new QuestReward(QuestReward.Type.ITEM, "", 1))));
        refused("DUNGEON_BAD_REWARD", one -> one.getDifficulties().getFirst().setRewards(
                List.of(new QuestReward(QuestReward.Type.EXPERIENCE, null, 0))));
        refused("DUNGEON_HAS_NO_NEXT", one -> one.getWon().setNext(NamespacedId.of("storynpcs:raid")));
        assertThatThrownBy(() -> new DungeonDifficulty("Very hard", "")).hasMessageContaining("letters a to z");
        assertThatThrownBy(() -> dungeon().setMaxPlayers(0)).hasMessageContaining("maxPlayers");
    }

    @Test
    @DisplayName("Every goal of a room says what it still needs")
    void rooms() {
        for (DungeonRoom.Goal goal : DungeonRoom.Goal.values()) {
            DungeonRoom room = room(goal);
            assertThat(room.problem() == null).as(goal.name()).isEqualTo(goal == DungeonRoom.Goal.SURVIVE);
            if (goal == DungeonRoom.Goal.USE) room.setBlock(new EventPoint(1, 65, 1));
            else room.setArea(HALL);
            assertThat(room.problem()).as(goal.name()).isNull();
        }
        DungeonRoom fight = room(DungeonRoom.Goal.DEFEAT);
        fight.setEnemies(List.of(new EventSquad(NamespacedId.of("minecraft:zombie"), 3)));
        assertThat(fight.problem()).isNull();
        fight.setEnemies(List.of(new EventSquad()));
        assertThat(fight.problem()).contains("enemies number 1");
    }

    @Test
    @DisplayName("Nobody builds or fights each other inside, but doors and chests work, unless its owner says otherwise")
    void rules() {
        Dungeon dungeon = dungeon();
        assertThat(dungeon.decision(RegionRule.BUILD)).isEqualTo(RegionRule.Decision.DENY);
        assertThat(dungeon.decision(RegionRule.CONTAINERS)).isEqualTo(RegionRule.Decision.ALLOW);
        dungeon.setRules(Map.of(RegionRule.BUILD, RegionRule.Decision.ALLOW));
        assertThat(dungeon.decision(RegionRule.BUILD)).isEqualTo(RegionRule.Decision.ALLOW);
    }

    @Test
    @DisplayName("The server knows every command in it, wherever it stands")
    void commands() {
        Dungeon dungeon = dungeon();
        dungeon.getWon().setCommands(List.of("say won"));
        dungeon.setRewards(List.of(new QuestReward(QuestReward.Type.COMMAND, "say chest", 1)));
        dungeon.setRandomRewards(List.of(new QuestReward(QuestReward.Type.COMMAND, "say random", 1)));
        dungeon.getDifficulties().getFirst().setRewards(List.of(new QuestReward(QuestReward.Type.COMMAND, "say normal", 1),
                new QuestReward(QuestReward.Type.ITEM, "minecraft:emerald", 1)));
        assertThat(dungeon.getAllCommands()).containsExactlyInAnyOrder("say won", "say chest", "say random", "say normal");
    }

    @Test
    @DisplayName("A copy of the file does not change with the first one")
    void copies() {
        Dungeon dungeon = dungeon();
        dungeon.setArrival(new DungeonSpot(5.5, 65, 5.5, 450));
        dungeon.setRooms(List.of(room(DungeonRoom.Goal.SURVIVE)));
        Dungeon copy = DungeonSerde.copy(dungeon);
        dungeon.getRooms().getFirst().setSeconds(99);
        dungeon.setRules(Map.of(RegionRule.BUILD, RegionRule.Decision.ALLOW));
        assertThat(copy.getRooms().getFirst().getSeconds()).isEqualTo(30);
        assertThat(copy.getRules()).isEmpty();
        assertThat(copy.getArrival()).isEqualTo(new DungeonSpot(5.5, 65, 5.5, 90));
        assertThat(copy.validate().getDiagnostics()).isEmpty();
    }
}
