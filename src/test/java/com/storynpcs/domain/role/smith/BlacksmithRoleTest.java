package com.storynpcs.domain.role.smith;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.role.smith.UpgradeStep.OnFail;
import com.storynpcs.yaml.CrossReferenceValidator;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import com.storynpcs.yaml.YamlDefinitionWriter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BlacksmithRoleTest {

    private static NpcDefinition load(String yaml) {
        var result = new ValidationResult();
        var npc = new YamlDefinitionLoader(new DefinitionRegistry()).loadNpc(yaml, "smith.yaml", result);
        assertThat(result.getDiagnostics()).isEmpty();
        return npc;
    }

    private static ValidationResult check(BlacksmithRole smith) {
        var npc = new NpcDefinition(NamespacedId.of("storynpcs:brunna"), "Brunna");
        npc.setBlacksmith(smith);
        return check(npc);
    }

    private static ValidationResult check(NpcDefinition npc) {
        var registry = new DefinitionRegistry();
        registry.registerNpc(npc);
        return CrossReferenceValidator.validate(registry);
    }

    @Test
    void theExampleSurvivesTheFile() throws Exception {
        NpcDefinition npc = load(Files.readString(Path.of("docs/creator/examples/blacksmith_npc.yaml")));
        assertThat(check(npc).getDiagnostics()).isEmpty();
        BlacksmithRole smith = load(new YamlDefinitionWriter().asText("npcs", npc)).getBlacksmith();
        assertThat(smith.getProtection()).isEqualTo(UpgradeCost.of("minecraft:nether_star", 1));
        UpgradeStep hard = smith.stepTo(9).orElseThrow();
        assertThat(List.of(hard.getFrom(), hard.getChance(), hard.getPrice(), hard.getOnFail()))
                .containsExactly(7, 40, 16, OnFail.LEVEL_LOST);
        assertThat(hard.getMaterials()).containsExactly(UpgradeCost.of("minecraft:diamond", 1),
                UpgradeCost.of("minecraft:blaze_powder", 4));
        assertThat(hard.getConditions()).hasSize(1);
        assertThat(smith.stepTo(5).orElseThrow().getPriceItem().itemId().getPath()).isEqualTo("gold_ingot");
        assertThat(smith.stepTo(3).orElseThrow().getPriceItem().itemId().getPath())
                .as("paid in emeralds when nothing else is said").isEqualTo("emerald");
    }

    @Test
    void aBlacksmithIsReadyWithOneLine() {
        NpcDefinition npc = load("schemaVersion: 1\nid: \"storynpcs:brunna\"\ndisplay: { name: \"Brunna\" }\nblacksmith: {}\n");
        assertThat(check(npc).getDiagnostics()).isEmpty();
        BlacksmithRole smith = npc.getBlacksmith();
        assertThat(smith.getMaxLevel()).isEqualTo(9);
        assertThat(smith.getSteps()).as("a new blacksmith never harms an item")
                .extracting(UpgradeStep::getOnFail).containsOnly(OnFail.NOTHING);
        for (int level = 1; level <= 9; level++) assertThat(smith.stepTo(level)).as("+" + level).isPresent();
        assertThat(smith.stepTo(10)).isEmpty();
    }

    @Test
    void aStepCountsUntilTheNextOne() {
        var smith = new BlacksmithRole();
        // In the order that somebody typed them.
        smith.setSteps(List.of(new UpgradeStep(6, 50, 1), new UpgradeStep(3, 80, 1)));
        assertThat(smith.stepTo(2)).as("somebody else must do the first ones").isEmpty();
        assertThat(smith.stepTo(3).orElseThrow().getChance()).isEqualTo(80);
        assertThat(smith.stepTo(5).orElseThrow().getChance()).isEqualTo(80);
        assertThat(smith.stepTo(9).orElseThrow().getChance()).isEqualTo(50);
    }

    @Test
    void failedTriesMakeTheNextOneLikelier() {
        var smith = new BlacksmithRole();
        var step = new UpgradeStep(1, 40, 1);
        assertThat(smith.chance(step, 0)).isEqualTo(40);
        assertThat(smith.chance(step, 3)).isEqualTo(70);
        assertThat(smith.chance(step, 6)).isEqualTo(100);
        assertThat(smith.chance(step, Integer.MAX_VALUE)).isEqualTo(100);
        smith.setFailBonus(0);
        assertThat(smith.chance(step, 50)).isEqualTo(40);
    }

    @Test
    void theSameItemIsAskedForOnce() {
        var smith = new BlacksmithRole();
        smith.setProtection(UpgradeCost.of("minecraft:emerald", 5));
        var step = new UpgradeStep(1, 40, 3, UpgradeCost.of("minecraft:diamond", 1), UpgradeCost.of("minecraft:emerald", 2));
        assertThat(smith.costs(step, false)).containsExactly(UpgradeCost.of("minecraft:emerald", 5), UpgradeCost.of("minecraft:diamond", 1));
        assertThat(smith.costs(step, true)).containsExactly(UpgradeCost.of("minecraft:emerald", 10), UpgradeCost.of("minecraft:diamond", 1));
        step.setPrice(1_000_000_000);
        assertThat(smith.costs(step, true).getFirst().count()).as("no more than there can be").isEqualTo(1_000_000_000);
        step.setPrice(0);
        step.setMaterials(List.of());
        assertThat(smith.costs(step, false)).isEmpty();
    }

    @Test
    void mistakesAreReported() {
        var smith = new BlacksmithRole();
        smith.setTakes(BlacksmithRole.Takes.CHOSEN);
        assertThat(check(smith).hasWarnings()).as("nothing chosen").isTrue();
        smith.setItems(List.of("#minecraft:swords", "minecraft:bow"));
        assertThat(check(smith).getDiagnostics()).isEmpty();
        smith.setItems(List.of("a sharp sword"));
        assertThat(check(smith).hasErrors()).as("no such id").isTrue();

        smith = new BlacksmithRole();
        smith.setSteps(List.of());
        assertThat(check(smith).hasWarnings()).as("no steps").isTrue();
        smith.setSteps(List.of(new UpgradeStep(12, 100, 1)));
        assertThat(check(smith).hasWarnings()).as("only above its highest level").isTrue();
        smith.setSteps(List.of(new UpgradeStep(1, 100, 1), new UpgradeStep(1, 50, 1)));
        assertThat(check(smith).hasWarnings()).as("two for one level").isTrue();
        var step = new UpgradeStep(1, 100, 1);
        step.setConditions(List.of(new DialogueCondition(DialogueCondition.Type.QUEST_STATUS, "a:gone", "==", "COMPLETED")));
        smith.setSteps(List.of(step));
        assertThat(check(smith).hasWarnings()).as("a quest that is not there").isTrue();
        step.setConditions(List.of(new DialogueCondition(DialogueCondition.Type.GEAR_LEVEL, "*", ">=", "many")));
        smith.setSteps(List.of(step));
        assertThat(check(smith).hasErrors()).as("no number").isTrue();
        step.setConditions(List.of(new DialogueCondition(DialogueCondition.Type.GEAR_LEVEL, "two words", ">=", "1")));
        assertThat(check(smith).hasErrors()).as("no item").isTrue();
    }

    @Test
    void limits() {
        var smith = new BlacksmithRole();
        var step = new UpgradeStep();
        for (Executable wrong : List.<Executable>of(
                () -> smith.setMaxLevel(0), () -> smith.setMaxLevel(100), () -> smith.setFailBonus(-1),
                () -> smith.setSteps(Collections.nCopies(21, step)), () -> smith.setItems(Collections.nCopies(33, "a:b")),
                () -> step.setFrom(0), () -> step.setChance(0), () -> step.setChance(101), () -> step.setPrice(-1),
                () -> step.setMaterials(Collections.nCopies(5, UpgradeCost.of("minecraft:stone", 1))),
                () -> UpgradeCost.of("minecraft:stone", -1), () -> UpgradeCost.of("minecraft:stone", 1_000_000_001))) {
            assertThrows(IllegalArgumentException.class, wrong);
        }
        assertAll(() -> smith.setItems(null), () -> smith.setTakes(null), () -> step.setOnFail(null),
                () -> step.setMaterials(null), () -> step.setConditions(null), () -> step.setPriceItem(null));
        assertThat(step.getPriceItem().itemId().getPath()).isEqualTo("emerald");
    }
}
