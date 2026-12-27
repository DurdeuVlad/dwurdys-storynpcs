package com.storynpcs.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dialogue.DialogueEdge;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dialogue.DialogueGraphValidator;
import com.storynpcs.domain.dialogue.DialogueNode;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.quest.QuestSerde;
import com.storynpcs.editor.DialogueGraphLayout;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.integration.OutsideKind.Measure;
import com.storynpcs.integration.OutsideKind.Use;
import com.storynpcs.runtime.quest.QuestText;
import com.storynpcs.service.StoryNpcsApplicationService;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.yaml.CrossReferenceValidator;
import com.storynpcs.yaml.DefinitionRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** What content can use of other mods, on a server where none of them is installed. */
class OutsideKindTest {

    private static final String LEVEL = "lifepath:skill_level";
    private static final String XP = "lifepath:skill_xp";
    private static final String MINING = "lifepath:mining";

    @Test
    void everyKindHasItsTextsAndTheNameOfItsMod() throws IOException {
        var texts = new ObjectMapper().readValue(
                Path.of("src/main/resources/assets/storynpcs/lang/en_us.json").toFile(), Map.class);
        List<String> needed = new ArrayList<>();
        for (OutsideMod mod : OutsideMod.values()) {
            for (OutsideKind kind : mod.kinds()) {
                assertThat(kind.id()).startsWith(mod.modId() + ":");
                assertThat(OutsideMod.of(kind)).isSameAs(mod);
                String form = FormText.PREFIX + kind.formText();
                needed.add(form);
                needed.add(form + ".target");
                if (kind.measure() == Measure.NUMBER || kind.canBe(Use.REWARD) && kind.hasAmount()) needed.add(form + ".value");
                if (kind.canBe(Use.STEP)) needed.add(kind.stepText());
                if (kind.canBe(Use.REWARD)) needed.add(kind.rewardText());
            }
        }
        assertThat(texts.keySet()).containsAll(needed);
        assertThat(OutsideMod.allKinds().map(OutsideKind::id)).doesNotHaveDuplicates();
    }

    @Test
    void customTypeSurvivesTheFileAndTheEditors() {
        Quest quest = new Quest(NamespacedId.of("storynpcs:dig"), "Dig");
        QuestObjective step = new QuestObjective("level", QuestObjective.Type.CUSTOM, MINING, 20);
        step.setCustomType(LEVEL);
        quest.getObjectives().add(step);
        QuestReward reward = new QuestReward(QuestReward.Type.CUSTOM, MINING, 100);
        reward.setCustomType(XP);
        quest.getRewards().add(reward);
        quest.getRewards().add(new QuestReward(QuestReward.Type.EXPERIENCE, "xp", 5));
        String json = QuestSerde.toJson(quest);
        Quest read = QuestSerde.fromJson(json).orElseThrow();
        assertThat(read.getObjectives().get(0).getCustomType()).isEqualTo(LEVEL);
        assertThat(read.getRewards().get(0).getCustomType()).isEqualTo(XP);
        assertThat(json.split("customType", -1)).as("other rewards stay as they were written").hasSize(3);

        var copy = DialogueGraphLayout.fromDialogueGraph(conversation(LEVEL, XP)).deepCopy();
        assertThat(copy.getEdges().get(0).getConditions().get(0).getCustomType()).isEqualTo(LEVEL);
        assertThat(copy.getEdges().get(0).getActions().get(0).getCustomType()).isEqualTo(XP);
    }

    @Test
    void contentForAMissingModIsFineAndOnlyMistakesAreReported() {
        assertThat(new DialogueGraphValidator().validate(conversation(LEVEL, XP)).getDiagnostics()).isEmpty();
        assertThat(check(LEVEL, "about", "20").hasErrors()).as("operator").isTrue();
        assertThat(check(LEVEL, ">=", "many").hasErrors()).as("number").isTrue();
        assertThat(check("lifepath:species", ">=", "").hasErrors()).as("a species is or is not").isTrue();
        assertThat(check("lifepath:species", "!=", "").getDiagnostics()).isEmpty();
        assertThat(check("", "==", "").hasErrors()).as("no kind").isTrue();
        assertThat(check(XP, ">=", "1").hasWarnings()).as("a reward is no condition").isTrue();
        ValidationResult newer = check("lifepath:from_a_newer_version", "==", "");
        assertThat(newer.hasErrors()).isFalse();
        assertThat(newer.hasWarnings()).isTrue();

        DefinitionRegistry registry = new DefinitionRegistry();
        Quest quest = new Quest(NamespacedId.of("storynpcs:own"), "Own");
        QuestObjective own = new QuestObjective("rite", QuestObjective.Type.CUSTOM, "rite", 1);
        own.setCustomType("mypack:rite");
        quest.getObjectives().add(own);
        registry.registerQuest(quest);
        assertThat(CrossReferenceValidator.validate(registry).hasErrors())
                .as("packs may use customType for scripts of their own").isFalse();
        quest.getRewards().add(new QuestReward(QuestReward.Type.CUSTOM, MINING, 5));
        assertThat(CrossReferenceValidator.validate(registry).hasErrors()).as("a reward without its kind").isTrue();
    }

    @Test
    void withoutTheModNothingIsMetAndNothingIsPromised(@TempDir Path dir) throws IOException {
        var service = new StoryNpcsApplicationService(new DefinitionRegistry(), new ProgressionRepository(dir),
                new EventPublisher());
        var mods = new Integrations(() -> null);
        service.setIntegrations(mods);
        mods.start(); // no game around, so no mod is found
        UUID player = UUID.randomUUID();
        assertThat(service.meetsConditions(player, List.of(DialogueCondition.outside(LEVEL, MINING, ">=", "1")))).isFalse();
        assertThat(service.meetsConditions(player, List.of(
                DialogueCondition.outside("lifepath:species", "lifepath:elf", "!=", "")))).isFalse();
        assertThat(mods.catalog(100)).as("only what the game itself knows").containsOnlyKeys("storynpcs:mod");
        assertThat(mods.reached(null, LEVEL, MINING, 5)).isZero();
        mods.give(null, XP, MINING, 5);

        Quest quest = new Quest(NamespacedId.of("storynpcs:dig"), "Dig");
        QuestReward reward = new QuestReward(QuestReward.Type.CUSTOM, MINING, 100);
        reward.setCustomType(XP);
        quest.getRewards().add(reward);
        assertThat(QuestText.rewards(quest, new DefinitionRegistry(), mods)).isEmpty();
    }

    @Test
    void playersReadTheNameOfTheModOrAReadableId() {
        QuestObjective step = new QuestObjective("level", QuestObjective.Type.CUSTOM, MINING, 20);
        step.setCustomType(LEVEL);
        var registry = new DefinitionRegistry();
        assertThat(args(QuestText.objective(step, registry, (kind, target) -> Optional.of(Component.literal("Bergbau")))))
                .containsExactly("Bergbau", "20");
        assertThat(args(QuestText.objective(step, registry, (kind, target) -> Optional.empty())))
                .containsExactly("Mining", "20");
        step.setCustomType("mypack:rite");
        assertThat(QuestText.objective(step, registry, (kind, target) -> Optional.empty()).getString()).isEqualTo("Mining");
    }

    private static List<String> args(Component text) {
        return java.util.Arrays.stream(((TranslatableContents) text.getContents()).getArgs())
                .map(arg -> arg instanceof Component part ? part.getString() : String.valueOf(arg)).toList();
    }

    private static ValidationResult check(String kind, String operator, String value) {
        ValidationResult result = ValidationResult.valid();
        DialogueGraphValidator.checkCondition(result, "here", DialogueCondition.outside(kind, MINING, operator, value), "BAD");
        return result;
    }

    private static DialogueGraph conversation(String condition, String gift) {
        var graph = new DialogueGraph(NamespacedId.of("storynpcs:talk"), "Talk", "start");
        var start = new DialogueNode("start", "Hello");
        var edge = new DialogueEdge("Teach me", "end");
        edge.setConditions(List.of(DialogueCondition.outside(condition, MINING, ">=", "20")));
        var action = new DialogueAction(DialogueAction.Type.CUSTOM, MINING, "50");
        action.setCustomType(gift);
        edge.setActions(List.of(action));
        start.getOptions().add(edge);
        graph.addNode(start);
        graph.addNode(new DialogueNode("end", "Done"));
        return graph;
    }
}
