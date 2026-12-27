package com.storynpcs.domain.board;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import com.storynpcs.domain.common.ValidationResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class BoardRollsTest {

    static final NamespacedId BOARD = NamespacedId.of("storynpcs:village/notices");

    static BoardTask hunt(String key, String target, int least, int most) {
        BoardTask task = new BoardTask(key, new QuestObjective(null, QuestObjective.Type.KILL_ENTITY, target, least));
        task.setMostCount(most);
        return task;
    }

    private static Quest quest(DefinitionRegistry registry, NamespacedId id) { return registry.getQuest(id).orElseThrow(); }

    @Test
    @DisplayName("A template from a file becomes quests with one of its targets, an amount in its range and its texts filled in")
    void templatesBecomeQuests() {
        DefinitionRegistry registry = new DefinitionRegistry();
        ValidationResult result = ValidationResult.valid();
        QuestBoard board = new YamlDefinitionLoader(registry).loadBoard("""
                id: storynpcs:village/notices
                name: Notice board
                chest:
                  - { type: ITEM, target: minecraft:diamond, amount: 1 }
                tasks:
                  - key: hunt
                    title: "Hunt @target"
                    description: "Defeat @count of them."
                    step: { type: KILL_ENTITY, target: "storynpcs:bandit", requiredCount: 5, region: "storynpcs:woods" }
                    otherTargets: [ "minecraft:wither_skeleton" ]
                    mostCount: 10
                    rewardsGrow: true
                    rewards:
                      - { type: EXPERIENCE, target: xp, amount: 50 }
                      - { type: COMMAND, target: "say hi", amount: 1 }
                """, "notices.yaml", result);
        assertThat(result.hasErrors()).as(result.toString()).isFalse();
        NpcDefinition bandit = new NpcDefinition();
        bandit.setId(NamespacedId.of("storynpcs:bandit"));
        bandit.getDisplay().setName("Red Bandit");
        registry.registerNpc(bandit);

        Set<String> titles = new HashSet<>();
        Set<Integer> amounts = new HashSet<>();
        for (int seed = 0; seed < 200; seed++) {
            NamespacedId id = BoardRolls.draw(BOARD, board.getTasks(), List.of(), 1, 100, seed).get(0);
            assertThat(BoardRolls.isRoll(id)).isTrue();
            assertThat(BoardRolls.boardOf(id)).contains(BOARD);
            Quest quest = quest(registry, id);
            assertThat(quest).isSameAs(quest(registry, id));
            QuestObjective step = quest.getObjectives().get(0);
            int count = step.getRequiredCount();
            assertThat(count).isBetween(5, 10);
            assertThat(step.getRegion()).isEqualTo("storynpcs:woods");
            assertThat(quest.getDescription()).isEqualTo("Defeat " + count + " of them.");
            assertThat(quest.getCategory()).isEqualTo("Notice board");
            assertThat(quest.getRewards().get(0).getAmount()).isEqualTo(10 * count);
            assertThat(quest.getRewards().get(quest.getRewards().size() - 1).getAmount()).isEqualTo(1);
            titles.add(quest.getTitle() + " " + step.getTarget());
            amounts.add(count);
        }
        assertThat(titles).containsExactlyInAnyOrder("Hunt Red Bandit storynpcs:bandit",
                "Hunt Wither skeleton minecraft:wither_skeleton");
        assertThat(amounts).containsExactlyInAnyOrder(5, 6, 7, 8, 9, 10);
        assertThat(registry.getAllQuests()).isEmpty();
    }

    @Test
    @DisplayName("A task follows its template: gone with its target, its key or its board, and changed with its texts")
    void tasksFollowTheirTemplate() {
        DefinitionRegistry registry = new DefinitionRegistry();
        QuestBoard board = new QuestBoard(BOARD, "Notices");
        board.setTasks(List.of(hunt("hunt", "minecraft:zombie", 3, 0)));
        registry.registerBoard(board);
        NamespacedId id = BoardRolls.draw(BOARD, board.getTasks(), List.of(), 1, 100, 1).get(0);
        assertThat(quest(registry, id).getTitle()).isEqualTo("Zombie");

        QuestBoard changed = board.copy();
        changed.getTasks().get(0).setTitle("Old bones");
        registry.registerBoard(changed);
        assertThat(quest(registry, id).getTitle()).isEqualTo("Old bones");

        QuestBoard other = board.copy();
        other.setTasks(List.of(hunt("hunt", "minecraft:husk", 3, 0)));
        registry.registerBoard(other);
        assertThat(registry.getQuest(id)).isEmpty();
        registry.registerBoard(board);
        assertThat(registry.getQuest(id)).isPresent();
        registry.removeBoard(BOARD);
        assertThat(registry.getQuest(id)).isEmpty();
        for (String broken : List.of("storynpcs_board:a", "storynpcs_board:a/b/c", "storynpcs_board:a/b/c/d",
                "storynpcs_board:storynpcs/village/notices/hunt/x-y-z")) {
            assertThat(registry.getQuest(NamespacedId.of(broken))).as(broken).isEmpty();
        }
    }

    @Test
    @DisplayName("A title does not end in a colon when anything counts")
    void titleOfAnyCatch() {
        DefinitionRegistry registry = new DefinitionRegistry();
        BoardTask task = new BoardTask();
        task.setKey("catch");
        task.setTitle("Catch of the day: @target");
        task.setStep(new QuestObjective("task", QuestObjective.Type.FISH_ITEM, "*", 2));
        QuestBoard board = new QuestBoard(BOARD, "Notices");
        board.setTasks(List.of(task));
        registry.registerBoard(board);
        NamespacedId id = BoardRolls.draw(BOARD, board.getTasks(), List.of(), 1, 100, 1).get(0);
        assertThat(quest(registry, id).getTitle()).isEqualTo("Catch of the day");
    }

    @Test
    @DisplayName("A quest that somebody wrote can be a task and is then one that can be done each time")
    void writtenQuests() {
        DefinitionRegistry registry = new DefinitionRegistry();
        Quest written = new Quest(NamespacedId.of("storynpcs:mill"), "The mill");
        written.setPrerequisites(List.of(NamespacedId.of("storynpcs:before")));
        written.setObjectives(List.of(new QuestObjective("a", QuestObjective.Type.CUSTOM, "a", 1),
                new QuestObjective("b", QuestObjective.Type.CUSTOM, "b", 1)));
        written.setRewards(List.of(new QuestReward(QuestReward.Type.EXPERIENCE, "xp", 5)));
        registry.registerQuest(written);
        BoardTask task = new BoardTask();
        task.setKey("mill");
        task.setQuest(written.getId());
        QuestBoard board = new QuestBoard(BOARD, "Notices");
        board.setTasks(List.of(task));
        registry.registerBoard(board);
        NamespacedId today = BoardRolls.draw(BOARD, board.getTasks(), List.of(), 3, 100, 1).get(0);
        NamespacedId tomorrow = BoardRolls.draw(BOARD, board.getTasks(), List.of(), 3, 101, 1).get(0);
        assertThat(today).isNotEqualTo(tomorrow);
        Quest quest = quest(registry, today);
        assertThat(quest.getId()).isEqualTo(today);
        assertThat(quest.getTitle()).isEqualTo("The mill");
        assertThat(quest.getObjectives()).hasSize(2);
        assertThat(quest.getPrerequisites()).isEmpty();
    }

    @Test
    @DisplayName("Tasks come from different templates while there are enough, and the weight says how often")
    void templatesByWeight() {
        List<BoardTask> tasks = List.of(hunt("a", "minecraft:zombie", 1, 20), hunt("b", "minecraft:husk", 1, 20),
                hunt("c", "minecraft:spider", 1, 20));
        tasks.get(tasks.size() - 1).setWeight(80);
        Map<String, Integer> first = new HashMap<>();
        for (int seed = 0; seed < 2000; seed++) {
            var drawn = BoardRolls.draw(BOARD, tasks, List.of(), 3, 7, seed);
            assertThat(drawn.stream().map(id -> BoardRolls.keyOf(id).orElseThrow())).containsExactlyInAnyOrder("a", "b", "c");
            first.merge(BoardRolls.keyOf(BoardRolls.draw(BOARD, tasks, List.of(), 1, 7, seed).get(0)).orElseThrow(), 1, Integer::sum);
        }
        assertThat(first.get("c")).isBetween(1500, 1700); // 80 of 100
        assertThat(first.get("a")).isBetween(140, 260); // 10 of 100

        var many = BoardRolls.draw(BOARD, tasks, List.of(), 6, 7, 1);
        assertThat(new HashSet<>(many)).hasSize(6);
        assertThat(BoardRolls.draw(BOARD, List.of(hunt("a", "minecraft:zombie", 5, 0)), List.of(), 4, 7, 1)).hasSize(1);
        assertThat(BoardRolls.draw(BOARD, List.of(), List.of(), 4, 7, 1)).isEmpty();
        assertThat(BoardRolls.draw(BOARD, tasks, List.of(), 3, 7, 5)).isEqualTo(BoardRolls.draw(BOARD, tasks, List.of(), 3, 7, 5));
    }
}
