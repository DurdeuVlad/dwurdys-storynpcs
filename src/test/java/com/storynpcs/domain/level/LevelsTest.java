package com.storynpcs.domain.level;

import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDefinitionSerde;
import com.storynpcs.domain.npc.NpcDropRoll;
import com.storynpcs.domain.npc.NpcInventory;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.domain.progression.PlayerProgression;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class LevelsTest {

    private static final LevelGrowth.Curve HEALTH = new LevelGrowth.Curve(10, 200, 400);

    @Test
    void healthGrowsByTheSameAmountEachLevel() {
        assertThat(HEALTH.factor(1, NpcRank.NORMAL, 1)).isEqualTo(1);
        assertThat(HEALTH.factor(11, NpcRank.NORMAL, 1)).isCloseTo(2, within(1e-9));
        assertThat(HEALTH.factor(11, NpcRank.ELITE, 1)).isCloseTo(4, within(1e-9));
        assertThat(HEALTH.factor(11, NpcRank.BOSS, 1)).isCloseTo(8, within(1e-9));
    }

    @Test
    void statsThatAreMeantForALevelCountAsWrittenThere() {
        assertThat(HEALTH.factor(20, NpcRank.NORMAL, 20)).isEqualTo(1);
        assertThat(HEALTH.factor(1, NpcRank.NORMAL, 11)).isCloseTo(0.5, within(1e-9));
        assertThat(HEALTH.factor(50, NpcRank.BOSS, NpcLevel.STATS_AS_WRITTEN)).isEqualTo(1);
        assertThat(HEALTH.factor(0, NpcRank.BOSS, 1)).as("no level").isEqualTo(1);
    }

    @Test
    void anNpcFarBelowAPlayerGivesLess() {
        assertThat(LevelGrowth.shareForPlayer(5, 100, 0)).as("switched off").isEqualTo(1);
        assertThat(LevelGrowth.shareForPlayer(10, 20, 10)).isEqualTo(1);
        assertThat(LevelGrowth.shareForPlayer(10, 22, 10)).isCloseTo(0.6, within(1e-9));
        assertThat(LevelGrowth.shareForPlayer(10, 60, 10)).isZero();
    }

    @Test
    void experienceOfALevelIsThatOfTheGame() {
        assertThat(List.of(0, 1, 16, 17, 30, 31, 32, 100).stream().map(PlayerLevelCurve::experienceAt))
                .containsExactly(0L, 7L, 352L, 394L, 1395L, 1507L, 1628L, 30970L);
        for (int level = 0; level <= 100; level++) {
            long needed = PlayerLevelCurve.needed(level, 100);
            assertThat(PlayerLevelCurve.levelAt(needed, 100, 100)).isEqualTo(level);
            if (level > 0) assertThat(PlayerLevelCurve.levelAt(needed - 1, 100, 100)).isEqualTo(level - 1);
        }
        assertThat(PlayerLevelCurve.levelAt(Long.MAX_VALUE, 100, 50)).isEqualTo(50);
        assertThat(PlayerLevelCurve.levelAt(4, 50, 100)).as("half as much is asked for").isEqualTo(1);
    }

    @Test
    void rangesStayWithinWhatTheServerAllows() {
        assertThat(new LevelRange(10, 20).upTo(15)).isEqualTo(new LevelRange(10, 15));
        assertThat(new LevelRange(30, 40).upTo(20)).isEqualTo(new LevelRange(20, 20));
        assertThat(new LevelRange(3, 5).pick(new Random(1))).isBetween(3, 5);
        assertThatThrownBy(() -> new LevelRange(5, 4)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LevelRange(0, 4)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theColorTellsHowHardItIs() {
        assertThat(LevelGap.of(25, 20)).isEqualTo(LevelGap.FAR_ABOVE);
        assertThat(LevelGap.of(23, 20)).isEqualTo(LevelGap.ABOVE);
        assertThat(LevelGap.of(18, 20)).isEqualTo(LevelGap.EVEN);
        assertThat(LevelGap.of(13, 20)).isEqualTo(LevelGap.BELOW);
        assertThat(LevelGap.of(12, 20)).isEqualTo(LevelGap.FAR_BELOW);
    }

    @Test
    void anNpcFileWithoutALevelStaysWithoutOne() {
        NpcDefinition npc = new NpcDefinition();
        assertThat(NpcDefinitionSerde.toJson(npc)).doesNotContain("\"level\"").doesNotContain("minLevel");

        NpcLevel level = new NpcLevel(10, 14);
        level.setRank(NpcRank.ELITE);
        level.setFrom(LevelSource.PLAYERS);
        level.setAbovePlayers(-2);
        npc.setLevel(level);
        NpcLevel read = NpcDefinitionSerde.fromJson(NpcDefinitionSerde.toJson(npc)).orElseThrow().getLevel();
        assertThat(read).usingRecursiveComparison().isEqualTo(level);
        assertThat(read.getRange()).isEqualTo(new LevelRange(10, 14));
    }

    @Test
    void dropsKeepTheirLevelsInTheFile() throws Exception {
        String file = """
                id: "storynpcs:wolf"
                inventory:
                  drops:
                    - item: {itemId: "minecraft:iron_ingot"}
                      chancePercent: 50
                      maxLevel: 9
                    - item: {itemId: "minecraft:diamond"}
                      chancePercent: 20
                      minLevel: 10
                """;
        var result = new com.storynpcs.domain.common.ValidationResult();
        NpcDefinition npc = new com.storynpcs.yaml.YamlDefinitionLoader(new com.storynpcs.yaml.DefinitionRegistry())
                .loadNpc(file, "wolf.yaml", result);
        assertThat(result.getDiagnostics()).isEmpty();
        NpcDefinition again = NpcDefinitionSerde.fromJson(NpcDefinitionSerde.toJson(npc)).orElseThrow();
        for (var inventory : java.util.List.of(npc.getInventory(), again.getInventory())) {
            assertThat(inventory.getDrops().get(0).getMaxLevel()).isEqualTo(9);
            assertThat(inventory.getDrops().get(1).getMinLevel()).isEqualTo(10);
        }
        npc.getInventory().setDrop(1, com.storynpcs.domain.npc.NpcItemStack.single(
                com.storynpcs.domain.common.NamespacedId.of("minecraft", "emerald")), 30);
        assertThat(npc.getInventory().getDrops().get(1).getMinLevel()).as("another item, the same levels").isEqualTo(10);
    }

    @Test
    void onlyTheLowestLevelMeansThatOne() {
        NpcLevel level = new NpcLevel();
        level.setMin(12);
        assertThat(level.getRange()).isEqualTo(new LevelRange(12, 12));
        assertThatThrownBy(() -> level.setMax(1001)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> level.setStatsFor(-1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> level.setAbovePlayers(101)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void dropsCanAskForALevel() {
        NpcInventory inventory = new NpcInventory();
        var iron = new NpcInventory.DropEntry(NpcItemStack.of(com.storynpcs.domain.common.NamespacedId.of("minecraft:iron_ingot"), 1, ""), 100);
        iron.setMaxLevel(9);
        var diamond = new NpcInventory.DropEntry(NpcItemStack.of(com.storynpcs.domain.common.NamespacedId.of("minecraft:diamond"), 1, ""), 100);
        diamond.setMinLevel(10);
        inventory.setDrops(List.of(iron, diamond));
        assertThat(dropped(inventory, 9)).containsExactly("minecraft:iron_ingot");
        assertThat(dropped(inventory, 10)).containsExactly("minecraft:diamond");
        assertThat(dropped(inventory, 0)).as("an NPC without a level").hasSize(2);
    }

    private static List<String> dropped(NpcInventory inventory, int level) {
        return NpcDropRoll.roll(inventory, level, new Random(1)).drops().stream()
                .map(drop -> drop.item().itemId().toString()).toList();
    }

    @Test
    void earnedExperienceIsKeptWithTheProgress() {
        PlayerProgression progress = new PlayerProgression(UUID.randomUUID());
        assertThat(progress.getEarnedExperience()).isEqualTo(PlayerProgression.EARNED_UNKNOWN);
        progress.setEarnedExperience(500);
        PlayerProgression copy = progress.copy();
        progress.setEarnedExperience(900);
        progress.restoreFrom(copy);
        assertThat(progress.getEarnedExperience()).isEqualTo(500);
    }
}
