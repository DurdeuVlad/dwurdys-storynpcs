package com.storynpcs.domain.ranking;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.RankingSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.domain.ranking.Ranking.Place;
import com.storynpcs.domain.ranking.Ranking.Score;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RankingTest {

    private static final NamespacedId CHIEF = NamespacedId.of("storynpcs:goblin_chief");
    private static final NamespacedId TROLL = NamespacedId.of("storynpcs:troll");

    @Test
    void equalValuesShareAPlaceAndTheNextStaysEmpty() {
        var ranking = Ranking.of(List.of(new Score("Cid", 5), new Score("bea", 9), new Score("Ana", 9),
                new Score("Dan", 0), new Score("Eve", -3)), false);
        assertThat(ranking.places()).containsExactly(new Place(1, "Ana", 9), new Place(1, "bea", 9), new Place(3, "Cid", 5));
        assertThat(ranking.top(2)).hasSize(2);
        assertThat(ranking.top(50)).hasSize(3);
        assertThat(ranking.nextAbove(ranking.indexOf("cid")).name()).isEqualTo("bea");
        assertThat(ranking.nextAbove(ranking.indexOf("bea"))).as("nobody is ahead of a shared first place").isNull();
        assertThat(ranking.indexOf("Dan")).isEqualTo(-1);
    }

    @Test
    void theShortestTimeWinsARace() {
        var ranking = Ranking.of(List.of(new Score("Ana", 75), new Score("Bea", 60), new Score("Cid", 0)), true);
        assertThat(ranking.places()).containsExactly(new Place(1, "Bea", 60), new Place(2, "Ana", 75));
    }

    @Test
    void valuesAreWrittenAsPeopleReadThem() {
        assertThat(ScoreFormat.NUMBER.write(1_234_567)).isEqualTo("1,234,567");
        assertThat(ScoreFormat.NUMBER.write(12_345_678)).isEqualTo("12M");
        assertThat(ScoreFormat.NUMBER.write(12_345_678_901L)).isEqualTo("12B");
        assertThat(ScoreFormat.TICKS.write(20 * 60 * 60 * 27)).isEqualTo("27h 00m");
        assertThat(ScoreFormat.SECONDS.write(65)).isEqualTo("1:05");
    }

    @Test
    void aWeekBeginsOnMondayAndAMonthOnItsFirst() {
        LocalDate sunday = LocalDate.of(2026, 12, 27);
        assertThat(RankingPeriod.WEEK.numberOf(sunday, DayOfWeek.MONDAY)).isEqualTo(RankingPeriod.WEEK.numberOf(sunday.minusDays(6), DayOfWeek.MONDAY))
                .isNotEqualTo(RankingPeriod.WEEK.numberOf(sunday.plusDays(1), DayOfWeek.MONDAY));
        assertThat(RankingPeriod.WEEK.numberOf(sunday, DayOfWeek.SUNDAY)).as("a week that begins on Sunday")
                .isNotEqualTo(RankingPeriod.WEEK.numberOf(sunday.minusDays(1), DayOfWeek.SUNDAY));
        assertThat(RankingPeriod.MONTH.numberOf(LocalDate.of(2026, 12, 31), DayOfWeek.MONDAY))
                .isEqualTo(RankingPeriod.MONTH.numberOf(LocalDate.of(2027, 1, 1), DayOfWeek.MONDAY) - 1);
        assertThat(RankingPeriod.DAY.numberOf(sunday, DayOfWeek.MONDAY)).isNotEqualTo(RankingPeriod.DAY.numberOf(sunday.plusDays(1), DayOfWeek.MONDAY));
        assertThat(RankingPeriod.ALL_TIME.numberOf(sunday, DayOfWeek.MONDAY)).isEqualTo(RankingPeriod.ALL_TIME.numberOf(sunday.plusYears(1), DayOfWeek.MONDAY));
    }

    @Test
    void theNumbersComeFromTheRecordOfThePlayer() throws Exception {
        var progress = new PlayerProgression(UUID.randomUUID());
        progress.setLastName("Ana");
        progress.setLastLevel(12);
        progress.setNpcDefeats(CHIEF, 3);
        progress.setNpcDefeats(TROLL, 4);
        progress.addBossDrop(CHIEF, "minecraft:diamond", 2);
        progress.addBossDrop(CHIEF, "minecraft:emerald", 1);
        progress.setFactionScore(NamespacedId.of("storynpcs:guild"), 250);
        progress.getEarnedTitles().add(NamespacedId.of("storynpcs:hero"));
        progress.getQuestState(NamespacedId.of("storynpcs:one")).setStatus(QuestProgressState.Status.COMPLETED);
        progress.getQuestState(NamespacedId.of("storynpcs:two")).setStatus(QuestProgressState.Status.IN_PROGRESS);
        // A quest for every day is open again, but was done.
        progress.getQuestState(NamespacedId.of("storynpcs:three")).setLastCompletedAtEpochMillis(1);

        // As it comes back from the disk.
        var json = new ObjectMapper();
        var player = RankedPlayer.of(json.readValue(json.writeValueAsString(progress), PlayerProgression.class), 12);
        assertThat(player.name()).isEqualTo("Ana");
        assertThat(player.hidden()).isFalse();
        assertThat(player.value(RankingBy.NPC_DEFEATS, "")).isEqualTo(7);
        assertThat(player.value(RankingBy.NPC_DEFEATS, CHIEF.toString())).isEqualTo(3);
        assertThat(player.value(RankingBy.BOSS_DROPS, CHIEF.toString())).isEqualTo(2);
        assertThat(player.value(RankingBy.BOSS_DROPS, TROLL.toString())).isZero();
        assertThat(player.value(RankingBy.FACTION, "storynpcs:guild")).isEqualTo(250);
        assertThat(player.value(RankingBy.FACTION, "")).isZero();
        assertThat(player.value(RankingBy.TITLES, "")).isEqualTo(1);
        assertThat(player.value(RankingBy.QUESTS, "")).isEqualTo(2);
        assertThat(player.value(RankingBy.LEVEL, "")).isEqualTo(12);
    }

    @Test
    void aCopyOfTheRecordKeepsWhatBoardsNeed() {
        var progress = new PlayerProgression(UUID.randomUUID());
        progress.setLastName("Ana");
        progress.setLastLevel(7);
        progress.setHiddenFromRankings(true);
        var copy = progress.copy();
        assertThat(copy.getLastName()).isEqualTo("Ana");
        assertThat(copy.getLastLevel()).isEqualTo(7);
        progress.setHiddenFromRankings(false);
        progress.restoreFrom(copy);
        assertThat(progress.isHiddenFromRankings()).isTrue();
    }

    @Test
    void onlyScoresCanBeTimesOrHaveTheLowestFirst() {
        var settings = new RankingSettings();
        settings.setLowestFirst(true);
        settings.setFormat(ScoreFormat.SECONDS);
        settings.setPeriod(RankingPeriod.WEEK);
        assertThat(settings.isLowestFirstInEffect()).isFalse();
        assertThat(settings.formatInEffect()).isEqualTo(ScoreFormat.NUMBER);
        assertThat(settings.periodInEffect()).isEqualTo(RankingPeriod.WEEK);
        settings.setBy(RankingBy.SCORE);
        assertThat(settings.isIncomplete()).isTrue();
        assertThat(settings.formatInEffect()).isEqualTo(ScoreFormat.SECONDS);
        assertThat(settings.periodInEffect()).as("nobody runs a race a little every day").isEqualTo(RankingPeriod.ALL_TIME);
        assertThatThrownBy(() -> settings.setLines(11)).hasMessage("the lines must be from 1 to 10");
    }

    @Test
    void theOrderInTheFileMakesNoDifference() {
        var settings = (RankingSettings) BlockKind.RANKING_BOARD.read("{\"target\":\"coins\",\"by\":\"SCORE\",\"size\":\"LARGE\"}");
        assertThat(settings.getTarget()).isEqualTo("coins");
        assertThat(settings.getSize().blocks()).isEqualTo(3);
    }
}
