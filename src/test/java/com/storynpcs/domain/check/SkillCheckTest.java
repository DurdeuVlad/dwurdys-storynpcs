package com.storynpcs.domain.check;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dialogue.DialogueGraphValidator;
import com.storynpcs.yaml.CrossReferenceValidator;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SkillCheckTest {

    private static final Path GUIDE = Path.of("docs/creator");

    @ParameterizedTest
    @CsvSource({"1, 10, 0, 35, 3", "1, 10, 0, 9, 0", "2, 5, 5, 100, 5", "-1, 10, 3, 90, -3", "1, 10, 0, -25, -2", "1000, 1, 0, 2147483647, 33554431"})
    @DisplayName("A bonus counts whole steps and stops at its limit")
    void worth(int amount, int per, int most, int number, int worth) {
        CheckBonus bonus = new CheckBonus("", amount);
        bonus.setFrom(DialogueCondition.Type.LEVEL);
        bonus.setPer(per);
        bonus.setMost(most);
        assertThat(bonus.worth(number)).isEqualTo(worth);
    }

    private static ValidationResult load(String yaml) {
        ValidationResult result = new ValidationResult();
        SkillCheck check = new YamlDefinitionLoader(new DefinitionRegistry()).loadCheck(yaml, "test.yaml", result);
        return result.hasErrors() ? result : check.validate();
    }

    @ParameterizedTest
    @DisplayName("Mistakes in a file are named")
    @ValueSource(strings = {"bonuses: [{from: QUEST_STATUS, target: 'a:b'}]", "bonuses: [{from: FACTION_POINTS}]",
            "bonuses: [{from: CUSTOM, target: 'a:b'}]", "bonuses: [{from: CUSTOM, customType: 'lifepath:species', target: 'a:b'}]",
            "bonuses: [{from: LEVEL, per: 0}]", "bonuses: [{amount: 1001}]", "bonuses: [null]", "dice: 1d1", "dice: many",
            "bonuses: [{conditions: [{type: CHECK, target: 'a:b', operator: '>=', value: '1'}]}]", "name: ''"})
    void mistakes(String line) {
        String name = line.startsWith("name") ? "" : "name: Charm\n";
        assertThat(load("schemaVersion: 1\nid: 'a:charm'\n" + name + line + "\n").hasErrors()).as(line).isTrue();
    }

    @Test
    @DisplayName("The examples of the guide are its text, and work together")
    void examples() throws Exception {
        String guide = Files.readString(GUIDE.resolve("CHECKS.md"));
        String skill = Files.readString(GUIDE.resolve("examples/scholar_check.yaml"));
        String talk = Files.readString(GUIDE.resolve("examples/runes_dialogue.yaml"));
        assertThat(guide).contains(skill).contains(talk);
        DefinitionRegistry registry = new DefinitionRegistry();
        ValidationResult result = new ValidationResult();
        var loader = new YamlDefinitionLoader(registry);
        SkillCheck check = loader.loadCheck(skill, "scholar_check.yaml", result);
        DialogueGraph graph = loader.loadDialogue(talk, "runes_dialogue.yaml", result);
        assertThat(result.getDiagnostics()).isEmpty();
        assertThat(check.validate().getDiagnostics()).isEmpty();
        assertThat(new DialogueGraphValidator().validate(graph).hasErrors()).isFalse();
        registry.registerDialogue(graph);
        assertThat(CrossReferenceValidator.validate(registry).formatReport(9)).contains("storynpcs:old_runes");
        registry.registerCheck(check);
        assertThat(CrossReferenceValidator.validate(registry).formatReport(9)).doesNotContain("GRAPH_CHECK_NOT_FOUND");
        assertThat(graph.getNode("door").orElseThrow().getOptions().getFirst().getCheck().getAfterFail())
                .isEqualTo(DialogueCheck.AfterFail.BETTER);
    }

    @Test
    @DisplayName("A copy is its own")
    void copies() {
        SkillCheck check = new SkillCheck(NamespacedId.of("a:charm"), "Charm");
        CheckBonus bonus = new CheckBonus("Kind", 2);
        bonus.setConditions(java.util.List.of(new DialogueCondition(DialogueCondition.Type.LEVEL, "PLAYER", ">=", "3")));
        check.setBonuses(java.util.List.of(bonus));
        check.setDice("2d6");
        SkillCheck copy = check.copy();
        bonus.setAmount(9);
        bonus.getConditions().getFirst().setValue("7");
        assertThat(copy.getBonuses().getFirst().getAmount()).isEqualTo(2);
        assertThat(copy.getBonuses().getFirst().getConditions().getFirst().getValue()).isEqualTo("3");
        assertThat(copy.diceOr(Dice.D20)).hasToString("2d6");
        assertThat(copy.label()).isEqualTo("Charm (2d6)");
        assertThat(SkillCheck.diceIn(copy.label())).contains(new Dice(2, 6));
        assertThat(SkillCheck.diceIn("Charm (old)")).isEmpty();
    }
}
