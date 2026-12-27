package com.storynpcs.zone;

import static org.assertj.core.api.Assertions.assertThat;

import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.BoardSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dungeon.Dungeon;
import com.storynpcs.domain.dungeon.DungeonDifficulty;
import com.storynpcs.domain.dungeon.DungeonRoom;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.role.smith.UpgradeStep;
import java.util.EnumSet;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Karrowmoor, which shows party dungeons, blacksmiths, coins and the auctioneer. */
class MiningTownTest extends BundledZoneTest {

    /** Where Merrowhaven ends. */
    private static final int LEVEL_SIXTEEN = 352;
    private static final String COIN = "storynpcs:coin";

    MiningTownTest() { super("mining_town", "karrowmoor"); }

    private static NamespacedId id(String path) { return new NamespacedId("karrowmoor", path); }

    private Dungeon dungeon(String path) {
        return registry.getAllDungeons().stream().filter(one -> one.getId().equals(id(path))).findFirst().orElseThrow();
    }

    @Test
    void eightQuestsLeadFromLevelSixteenToLevelTwenty() {
        int points = LEVEL_SIXTEEN + quests().stream().flatMap(one -> one.getRewards().stream())
                .filter(one -> one.getType() == QuestReward.Type.EXPERIENCE).mapToInt(QuestReward::getAmount).sum();
        assertThat(level(LEVEL_SIXTEEN)).isEqualTo(16);
        assertThat(level(points)).isEqualTo(20);
        assertThat(quests().stream().map(one -> one.getPrerequisites().stream().map(NamespacedId::getPath).toList()))
                .containsExactly(List.of(), List.of("k1_paid_in_coin"), List.of("k1_paid_in_coin"), List.of("k1_paid_in_coin"),
                        List.of("k1_paid_in_coin"), List.of("k2_a_better_edge", "k5_the_missing_shift"),
                        List.of("k6_the_masters_price"), List.of("k7_the_last_smith"));
    }

    @Test
    void questsAreOffered() { conversationsOfferEachQuestWhenItIsOpen(); }

    /** Coins are the money of this town, so every quest and every task of the board pays some. */
    @Test
    void workIsPaidInCoins() {
        assertThat(quests()).allSatisfy(quest -> assertThat(quest.getRewards())
                .anyMatch(one -> COIN.equals(one.getTarget()) && one.getAmount() > 0));
        assertThat(registry.getAllBoards()).singleElement().satisfies(board -> {
            assertThat(board.getTasks().size()).isGreaterThan(board.getTasksPerPlayer());
            assertThat(board.getTasks()).allSatisfy(task -> assertThat(task.getRewards())
                    .anyMatch(one -> COIN.equals(one.getTarget())));
        });
        assertThat(blocks(BlockKind.QUEST_BOARD)).hasSize(2).allSatisfy(one -> assertThat(
                ((BoardSettings) BlockKind.QUEST_BOARD.read(one.data().getStringOr("Settings", ""))).getBoard())
                .isEqualTo("karrowmoor:mine_work"));
    }

    /** Between them the two dungeons are the example for every goal that a room can have. */
    @Test
    void dungeonsShowEveryGoal() {
        assertThat(registry.getAllDungeons()).hasSize(2);
        assertThat(registry.getAllDungeons().stream().flatMap(one -> one.getRooms().stream()).map(DungeonRoom::getGoal)
                .collect(Collectors.toSet())).isEqualTo(EnumSet.allOf(DungeonRoom.Goal.class));
        assertThat(dungeon("old_shaft").getDifficulties()).hasSize(1);
        assertThat(dungeon("ember_vault").getDifficulties()).extracting(DungeonDifficulty::isAfterPrevious)
                .containsExactly(false, true, true);
    }

    /** The first smith cannot do harm. The second one is honest about it, and an ember from the vault keeps the gear safe. */
    @Test
    void smithsGoFromSafeToRisky() {
        var ulla = registry.getNpc(id("ulla")).orElseThrow().getBlacksmith();
        var haldor = registry.getNpc(id("haldor")).orElseThrow().getBlacksmith();
        assertThat(ulla.getMaxLevel()).isEqualTo(3);
        assertThat(ulla.getSteps()).allMatch(step -> step.getChance() == 100);
        assertThat(haldor.stepTo(4).orElseThrow().getOnFail()).isEqualTo(UpgradeStep.OnFail.NOTHING);
        assertThat(haldor.stepTo(9).orElseThrow().getOnFail()).isEqualTo(UpgradeStep.OnFail.LEVEL_LOST);
        assertThat(haldor.getSteps()).allMatch(step -> !step.getConditions().isEmpty());
        // The ember that the vault gives is the one that he asks for, down to the color of its name.
        String ember = haldor.getProtection().item().toString();
        assertThat(dungeon("ember_vault").getRewards()).anyMatch(one -> ember.contains("Everhot Ember")
                && one.getItemData() != null && ember.endsWith(one.getItemData()));
    }

    @Test
    void rankingBoardsShowDungeonsCoinsAndTheBoss() {
        assertThat(rankingsWithRoom()).extracting(one -> one.getBy().name())
                .containsExactlyInAnyOrder("DUNGEONS", "COINS", "NPC_DEFEATS");
    }

    /** Each title can be earned: by conditions or by a quest. */
    @Test
    void everyTitleCanBeEarned() {
        assertThat(registry.getAllTitles()).hasSize(5);
        var given = registry.getAllQuests().stream().flatMap(one -> one.getRewards().stream())
                .filter(one -> one.getType() == QuestReward.Type.TITLE).map(QuestReward::getTarget).collect(Collectors.toSet());
        assertThat(registry.getAllTitles()).allMatch(title -> title.getConditions().isEmpty()
                == given.contains(title.getId().toString()));
    }
}
