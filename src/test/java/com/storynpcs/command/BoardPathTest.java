package com.storynpcs.command;

import com.storynpcs.domain.board.BoardReset;
import com.storynpcs.domain.board.BoardTask;
import com.storynpcs.domain.board.QuestBoard;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BoardPathTest {

    private static QuestBoard change(String... steps) {
        QuestBoard board = new QuestBoard(NamespacedId.of("storynpcs:town"), "Town");
        for (String step : steps) {
            String[] words = step.split(" ", 3);
            board = words[0].equals("add") ? BoardPath.add(board, words[1], words[2])
                    : BoardPath.set(board, words[1], words[2]);
        }
        return board;
    }

    @Test
    @DisplayName("A task can be a dungeon; ours need no namespace")
    void dungeonTask() {
        QuestBoard board = BoardPath.add(new QuestBoard(NamespacedId.of("storynpcs:town"), "Town"), "tasks", "dungeon crypt#hard,* 1-2");
        assertThat(board.getTasks().getFirst().getStep().getTarget()).isEqualTo("storynpcs:crypt#hard");
        assertThat(board.getTasks().getFirst().getOtherTargets()).containsExactly("*");
        assertThat(board.validate().hasErrors()).isFalse();
    }

    @Test
    @DisplayName("A whole board can be made with commands alone, in short words")
    void fromNothing() {
        QuestBoard board = change("add tasks defeat zombie,minecraft:husk 5-10", "add tasks quest lost_ring",
                "add tasks talk smith", "add tasks {step: {id: a, type: FISH_ITEM, target: '*'}, weight: 3}",
                "set tasks.1.step.region storynpcs:woods", "add tasks.1.rewards item emerald 2",
                "set tasks.1.rewardsGrow true", "set tasksPerPlayer 4", "set reset weekly", "set swap.priceItem gold_ingot",
                "set swap.price 5", "add chest experience 200", "set tasksForChest 3");
        assertThat(board.validate().isValid()).as(board.validate().formatReport(9)).isTrue();
        assertThat(board.getTasks()).extracting(BoardTask::getKey).startsWith("task_1", "task_2", "task_3").doesNotHaveDuplicates()
                .noneMatch(String::isEmpty);
        BoardTask hunt = board.getTasks().getFirst();
        assertThat(hunt.targets()).containsExactly("minecraft:zombie", "minecraft:husk");
        assertThat(hunt.leastCount()).isEqualTo(5);
        assertThat(hunt.highestCount()).isEqualTo(10);
        assertThat(hunt.getStep().getRegion()).isEqualTo("storynpcs:woods");
        assertThat(hunt.getRewards()).extracting(QuestReward::getTarget).containsExactly("minecraft:emerald");
        assertThat(board.getTasks().get(1).getQuest()).hasToString("storynpcs:lost_ring");
        assertThat(board.getTasks().get(2).targets()).containsExactly("storynpcs:smith");
        assertThat(board.getTasks().get(3).getStep().getType()).isEqualTo(QuestObjective.Type.FISH_ITEM);
        assertThat(board.getReset()).isEqualTo(BoardReset.WEEKLY);
        assertThat(board.getSwap().getPriceItem().itemId()).hasToString("minecraft:gold_ingot");
        assertThat(board.getChest()).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "tasks | defeat | say what to do with what",
            "tasks | paint minecraft:wall | is none of quest, defeat",
            "tasks | defeat minecraft:zombie many | is no amount",
            "tasks | defeat , 3 | names nothing",
            "towers | 3 | a board has no 'towers'",
    })
    void saysWhatIsWrong(String path, String value, String words) {
        assertThatThrownBy(() -> change("add " + path + " " + value))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(words);
    }

    @Test
    @DisplayName("What is brought is taken away, what is collected is kept")
    void bringOrCollect() {
        QuestBoard board = change("add tasks bring wheat 16-32", "add tasks collect wheat 16");
        assertThat(board.getTasks()).extracting(task -> task.getStep().isConsume()).containsExactly(true, false);
    }

    @Test
    void offersWhatFits() {
        assertThat(BoardPath.suggest(change("add tasks quest a"), "tasks.")).containsExactly("tasks.1");
        assertThat(BoardPath.suggest(null, "")).contains("tasks", "chest", "swap", "tasksPerPlayer");
        assertThat(BoardPath.suggestValues("reset", false)).contains("daily", "weekly", "hours");
        assertThat(BoardPath.suggestValues("tasks", true)).anyMatch(example -> example.startsWith("defeat "));
    }
}
