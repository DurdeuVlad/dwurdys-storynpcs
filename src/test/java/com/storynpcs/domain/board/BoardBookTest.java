package com.storynpcs.domain.board;

import com.storynpcs.domain.board.BoardBook.Refusal;
import com.storynpcs.domain.board.BoardBook.State;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.domain.progression.QuestProgressState.Status;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.quest.RepeatSchedule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class BoardBookTest {

    private static final Instant NOON = Instant.parse("2026-12-27T12:00:00Z");
    private static final Instant NEXT_NOON = Instant.parse("2026-12-28T12:00:00Z");
    private static final Instant THIRD_NOON = Instant.parse("2026-12-29T12:00:00Z");

    private final PlayerProgression player = new PlayerProgression(java.util.UUID.randomUUID());
    private QuestBoard board;
    private long chance = 1;

    @BeforeEach
    void setUp() {
        board = new QuestBoard(BoardRollsTest.BOARD, "Notices");
        board.setTasks(IntStream.range(0, 8).mapToObj(i -> BoardRollsTest.hunt("t" + i, "minecraft:zombie", 1, 50)).toList());
        board.setChest(List.of(new QuestReward(QuestReward.Type.EXPERIENCE, "xp", 5)));
    }

    private BoardBook at(Instant now) {
        BoardBook book = new BoardBook(player, board);
        book.refresh(board.getReset().periodAt(now, RepeatSchedule.utcDefault(), board.getResetHours()),
                task -> true, id -> BoardRolls.keyOf(id).flatMap(board::task).isPresent(), chance++);
        return book;
    }

    private void set(NamespacedId task, Status status) { player.getQuestState(task).setStatus(status); }

    @Test
    @DisplayName("The same tasks stay all day; the next day brings others, except for one that is begun")
    void newTasksEachDay() {
        List<NamespacedId> first = at(NOON).tasks();
        assertThat(first).hasSize(3).doesNotHaveDuplicates();
        BoardBook again = at(NOON.plusSeconds(3600));
        assertThat(again.tasks()).isEqualTo(first);
        assertThat(again.isChanged()).isFalse();

        set(first.get(0), Status.COMPLETED);
        set(first.get(1), Status.IN_PROGRESS);
        BoardBook next = at(NEXT_NOON);
        assertThat(next.isChanged()).isTrue();
        assertThat(next.tasks()).hasSize(3).contains(first.get(1)).doesNotContain(first.get(0), first.get(2));
        assertThat(player.getQuests()).containsOnlyKeys(first.get(1));
        assertThat(player.getPastBoardTasks()).as("rankings still count what was done").isEqualTo(1);

        board.setKeepBegun(false);
        assertThat(at(THIRD_NOON).tasks()).hasSize(3).doesNotContain(first.get(1));
        assertThat(player.getQuests()).isEmpty();
    }

    @Test
    @DisplayName("A task of yesterday that is finished today counts for today, and only once")
    void finishedAfterMidnight() {
        List<NamespacedId> first = at(NOON).tasks();
        set(first.get(0), Status.COMPLETED);
        player.getQuestState(first.get(0)).setLastCompletedAtEpochMillis(NOON.toEpochMilli());
        set(first.get(1), Status.COMPLETED);
        player.getQuestState(first.get(1)).setLastCompletedAtEpochMillis(NEXT_NOON.toEpochMilli());
        board.setTasksForChest(2);
        BoardBook next = at(NEXT_NOON);
        assertThat(next.tasks()).contains(first.get(1)).doesNotContain(first.get(0));
        assertThat(next.done()).isEqualTo(1);
        assertThat(next.chests()).as("only one was done yesterday").isZero();
        assertThat(at(THIRD_NOON).tasks()).doesNotContain(first.get(1));
    }

    @Test
    @DisplayName("The chest opens once after the last task, and an earned one waits past midnight")
    void chest() {
        List<NamespacedId> tasks = at(NOON).tasks();
        set(tasks.get(0), Status.COMPLETED);
        set(tasks.get(1), Status.COMPLETED);
        assertThat(at(NOON).openChest()).contains(Refusal.CHEST_CLOSED);
        board.setTasksForChest(2);
        assertThat(at(NOON).chests()).isEqualTo(1);
        assertThat(at(NEXT_NOON).chests()).isEqualTo(1);
        at(NEXT_NOON).tasks().forEach(task -> set(task, Status.COMPLETED));
        BoardBook book = at(NEXT_NOON);
        assertThat(book.chests()).isEqualTo(2);
        assertThat(book.openChest()).isEmpty();
        assertThat(book.openChest()).isEmpty();
        assertThat(book.isChestOpened()).isTrue();
        assertThat(book.openChest()).contains(Refusal.CHEST_CLOSED);
        assertThat(at(THIRD_NOON).chests()).isZero();
    }

    @Test
    @DisplayName("A swap brings something else for a rising price, until none are left for the day")
    void swaps() {
        board.getSwap().setMost(3);
        board.getSwap().setPrice(2);
        board.getSwap().setRise(3);
        BoardBook book = at(NOON);
        int[] prices = {0, 2, 5};
        for (int price : prices) {
            NamespacedId task = book.tasks().get(1);
            assertThat(book.swapPrice()).isEqualTo(price);
            assertThat(book.swap(task, any -> true, chance++)).isEmpty();
            assertThat(book.tasks()).hasSize(3).doesNotHaveDuplicates().doesNotContain(task);
            assertThat(book.tasks().stream().map(BoardRolls::keyOf).distinct()).hasSize(3);
        }
        assertThat(book.swap(book.tasks().get(0), any -> true, chance++)).contains(Refusal.NO_SWAPS_LEFT);
        assertThat(at(NEXT_NOON).swapsLeft()).isEqualTo(3);
        NamespacedId begun = at(NEXT_NOON).tasks().get(0);
        set(begun, Status.IN_PROGRESS);
        assertThat(at(NEXT_NOON).swap(begun, any -> true, 1)).contains(Refusal.ALREADY_BEGUN);
        assertThat(at(NEXT_NOON).swap(at(NEXT_NOON).tasks().get(1), any -> false, 1)).contains(Refusal.NOTHING_ELSE);
    }

    @Test
    @DisplayName("A task can be given up and begun again, and one that failed too; a finished one can't")
    void giveUp() {
        NamespacedId task = at(NOON).tasks().get(0);
        assertThat(at(NOON).giveUp(task)).contains(Refusal.NOT_BEGUN);
        set(task, Status.IN_PROGRESS);
        player.getQuestState(task).incrementCount("task", 4);
        assertThat(at(NOON).giveUp(task)).isEmpty();
        assertThat(at(NOON).stateOf(task)).isEqualTo(State.OPEN);
        assertThat(player.getQuests()).doesNotContainKey(task);
        set(task, Status.FAILED);
        assertThat(at(NOON).checkBegin(task)).isEmpty();
        set(task, Status.COMPLETED);
        assertThat(at(NOON).checkBegin(task)).contains(Refusal.ALREADY_DONE);
        assertThat(at(NOON).giveUp(task)).contains(Refusal.NOT_BEGUN);
    }

    @Test
    @DisplayName("A shared task takes the place of an open one")
    void sharing() {
        List<NamespacedId> mine = at(NOON).tasks();
        NamespacedId shared = NamespacedId.of("storynpcs_board:storynpcs/village/notices/t0/99-ab-1");
        set(mine.get(2), Status.IN_PROGRESS);
        assertThat(at(NOON).takeOver(shared)).isEmpty();
        assertThat(at(NOON).tasks()).containsExactly(mine.get(0), shared, mine.get(2));
        assertThat(at(NOON).takeOver(shared)).isEmpty();
        at(NOON).tasks().forEach(task -> set(task, Status.IN_PROGRESS));
        assertThat(at(NOON).takeOver(shared)).contains(Refusal.ALREADY_BEGUN);
        assertThat(at(NOON).takeOver(NamespacedId.of("storynpcs_board:a/b/t0/1-a-1"))).contains(Refusal.NO_ROOM);
    }

    @Test
    @DisplayName("Tasks follow the board at once when its owner changes it")
    void ownerChangesTheBoard() {
        List<NamespacedId> before = at(NOON).tasks();
        board.setTasksPerPlayer(5);
        assertThat(at(NOON).tasks()).hasSize(5).containsAll(before);
        board.setTasksPerPlayer(2);
        assertThat(at(NOON).tasks()).isEqualTo(before.subList(0, 2));
        String gone = BoardRolls.keyOf(before.get(0)).orElseThrow();
        board.setTasks(board.getTasks().stream().filter(task -> !task.getKey().equals(gone)).toList());
        assertThat(at(NOON).tasks()).hasSize(2).doesNotContain(before.get(0)).contains(before.get(1));
    }

    @Test
    @DisplayName("With the same tasks for everyone two players get the same")
    void sameForEveryone() {
        board.setSameForEveryone(true);
        var mine = at(NOON).tasks();
        BoardBook other = new BoardBook(new PlayerProgression(), board);
        other.refresh(BoardReset.DAILY.periodAt(NOON, RepeatSchedule.utcDefault(), 1), task -> true, id -> true, 12345);
        assertThat(other.tasks()).isEqualTo(mine);
        assertThat(at(NEXT_NOON).tasks()).isNotEqualTo(mine);
    }

    @Test
    @DisplayName("A record survives being copied and restored")
    void copies() {
        at(NOON);
        PlayerProgression before = player.copy();
        List<NamespacedId> tasks = at(NOON).tasks();
        at(NOON).swap(tasks.get(0), any -> true, 9);
        assertThat(at(NOON).tasks()).isNotEqualTo(tasks);
        player.restoreFrom(before);
        assertThat(at(NOON).tasks()).isEqualTo(tasks);
    }

    @Test
    @DisplayName("Days begin at the hour and in the time zone of the server, also when the clocks change")
    void periods() {
        var bucharest = new RepeatSchedule(ZoneId.of("Europe/Bucharest"), 4, DayOfWeek.SUNDAY);
        var day = BoardReset.DAILY.periodAt(Instant.parse("2026-12-27T01:59:00Z"), bucharest, 1);
        assertThat(day.start()).isEqualTo("2026-12-26T02:00:00Z");
        assertThat(day.end()).isEqualTo("2026-12-27T02:00:00Z");
        var week = BoardReset.WEEKLY.periodAt(NOON, bucharest, 1);
        assertThat(week.start()).isEqualTo("2026-12-27T02:00:00Z");
        assertThat(week.end()).isEqualTo("2027-01-03T02:00:00Z");
        var hours = BoardReset.HOURS.periodAt(Instant.parse("2026-12-27T23:30:00Z"), RepeatSchedule.utcDefault(), 9);
        assertThat(hours.start()).isEqualTo("2026-12-27T18:00:00Z");
        assertThat(hours.end()).isEqualTo("2026-12-28T00:00:00Z");
        var longDay = BoardReset.DAILY.periodAt(Instant.parse("2026-10-25T12:00:00Z"),
                new RepeatSchedule(ZoneId.of("Europe/Bucharest"), 0, DayOfWeek.MONDAY), 1);
        assertThat(longDay.start()).isEqualTo("2026-10-24T21:00:00Z");
        assertThat(longDay.end()).isEqualTo("2026-10-25T22:00:00Z");
    }
}
