package com.storynpcs.zone;

import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.BoardSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.DropLog;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestReward;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Merrowhaven, which shows quest boards, world events, titles, the log of boss drops and ranking boards. */
class MarketTownTest extends BundledZoneTest {

    /** Where Larkhill ends. */
    private static final int LEVEL_TEN = 160;

    MarketTownTest() { super("market_town", "merrowhaven"); }

    private static NamespacedId id(String path) { return new NamespacedId("merrowhaven", path); }

    @Test
    void eightQuestsLeadFromLevelTenToLevelSixteen() {
        List<Quest> quests = quests();
        assertThat(quests).hasSize(8);
        int points = LEVEL_TEN + quests.stream().flatMap(one -> one.getRewards().stream())
                .filter(one -> one.getType() == QuestReward.Type.EXPERIENCE).mapToInt(QuestReward::getAmount).sum();
        assertThat(level(LEVEL_TEN)).isEqualTo(10);
        assertThat(level(points)).isEqualTo(16);
        // The first one opens the town; the fights come one after the other.
        assertThat(quests.stream().map(one -> one.getPrerequisites().stream().map(NamespacedId::getPath).toList()))
                .containsExactly(List.of(), List.of("m1_market_day"), List.of("m1_market_day"), List.of("m1_market_day"),
                        List.of("m1_market_day"), List.of("m5_the_late_wagon"), List.of("m6_hold_the_gate"),
                        List.of("m7_the_toll_king"));
    }

    @Test
    void questsAreOffered() { conversationsOfferEachQuestWhenItIsOpen(); }

    @Test
    void boardsHaveEnoughWorkForManyDays() {
        assertThat(registry.getAllBoards()).hasSize(2).allSatisfy(board -> {
            assertThat(board.getTasks().size()).isGreaterThan(board.getTasksPerPlayer());
            assertThat(board.getChest()).isNotEmpty();
        });
        assertThat(blocks(BlockKind.QUEST_BOARD)).extracting(one ->
                ((BoardSettings) BlockKind.QUEST_BOARD.read(one.data().getStringOr("Settings", ""))).getBoard())
                .containsOnly("merrowhaven:town_work", "merrowhaven:bounties");
    }

    /** Each title can be earned: by conditions, by a quest or by an event. */
    @Test
    void everyTitleCanBeEarned() {
        assertThat(registry.getAllTitles()).hasSize(6);
        var given = Stream.concat(registry.getAllQuests().stream().flatMap(one -> one.getRewards().stream()),
                        registry.getAllEvents().stream().flatMap(one -> one.getRewards().stream()))
                .filter(one -> one.getType() == QuestReward.Type.TITLE).map(QuestReward::getTarget).collect(Collectors.toSet());
        assertThat(registry.getAllTitles()).allMatch(title -> title.getConditions().isEmpty()
                == given.contains(title.getId().toString()));
        int drops = DropLog.of(registry.getNpc(id("vask")).orElseThrow().getInventory()).size();
        assertThat(registry.getTitle(id("heir")).orElseThrow().getConditions()).singleElement()
                .satisfies(one -> assertThat(one.getValue()).isEqualTo(String.valueOf(drops)));
    }

    @Test
    void threeRankingBoards() { assertThat(rankingsWithRoom()).hasSize(3); }

    @Test
    void eventsFitTheTown() {
        assertThat(registry.getAllEvents()).hasSize(3).allSatisfy(event -> {
            assertThat(event.validate().isValid()).as(event.getName()).isTrue();
            assertThat(event.getStarts()).isNotEmpty();
            // Nobody comes back to a lost town that nobody was near.
            assertThat(event.isLostWhenNobodyCame()).isFalse();
        });
        var winter = registry.getEvent(id("winter_fire")).orElseThrow();
        assertThat(winter.isOpenOn(LocalDate.of(2027, 12, 24))).isTrue();
        assertThat(winter.isOpenOn(LocalDate.of(2027, 7, 1))).isFalse();
    }
}
