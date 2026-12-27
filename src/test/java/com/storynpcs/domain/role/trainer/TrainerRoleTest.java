package com.storynpcs.domain.role.trainer;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.progression.LessonRecord;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.domain.role.RoleSerde;
import com.storynpcs.yaml.CrossReferenceValidator;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import com.storynpcs.yaml.YamlDefinitionWriter;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TrainerRoleTest {

    private static final NamespacedId BRAKKA = NamespacedId.of("storynpcs:brakka");

    private static NpcDefinition load(String yaml) {
        var result = new ValidationResult();
        var npc = new YamlDefinitionLoader(new DefinitionRegistry()).loadNpc(yaml, "brakka.yaml", result);
        assertThat(result.getDiagnostics()).isEmpty();
        return npc;
    }

    private static ValidationResult check(NpcDefinition npc) {
        var registry = new DefinitionRegistry();
        registry.registerNpc(npc);
        return CrossReferenceValidator.validate(registry);
    }

    @Test
    void theExampleSurvivesTheFile() throws Exception {
        NpcDefinition npc = load(Files.readString(Path.of("docs/creator/examples/miner_trainer.yaml")));
        assertThat(check(npc).getDiagnostics()).isEmpty();
        NpcDefinition again = load(new YamlDefinitionWriter().asText("npcs", npc));
        Lesson deep = again.getTrainer().lesson("deep").orElseThrow();
        assertThat(deep.getPriceItem().itemId().toString()).isEqualTo("minecraft:gold_ingot");
        assertThat(List.of(deep.getPrice(), deep.getPriceLevels(), deep.getTimesPerPlayer(), deep.getWaitTicks()))
                .containsExactly(3, 2, 5, 24_000);
        assertThat(deep.getConditions().getFirst().getCustomType()).isEqualTo("lifepath:skill_level");
        assertThat(again.getTrainer().lesson("pick").orElseThrow().getPriceItem().itemId().getPath())
                .as("paid in emeralds when nothing else is said").isEqualTo("emerald");
    }

    @Test
    void mistakesInALessonAreReported() {
        var npc = new NpcDefinition(BRAKKA, "Brakka");
        npc.setTrainer(new TrainerRole());
        npc.getTrainer().setLessons(List.of(new Lesson("a", "lifepath:skill_xp", "lifepath:mining", 1)));
        assertThat(check(npc).getDiagnostics()).isEmpty();
        npc.getTrainer().setLessons(List.of(new Lesson("a", "lifepath:skill_xp", "lifepath:mining", 1),
                new Lesson("a", "lifepath:skill_xp", "lifepath:mining", 1)));
        assertThat(check(npc).hasErrors()).as("two with one id").isTrue();
        npc.getTrainer().setLessons(List.of(new Lesson("a", "", "lifepath:mining", 1)));
        assertThat(check(npc).hasErrors()).as("teaches nothing").isTrue();
        npc.getTrainer().setLessons(List.of(new Lesson("a", "lifepath:skill_xp", "", 1)));
        assertThat(check(npc).hasErrors()).as("no skill").isTrue();
        npc.getTrainer().setLessons(List.of(new Lesson("a", "lifepath:skill_level", "lifepath:mining", 1)));
        assertThat(check(npc).hasWarnings()).as("a level can be asked for, not taught").isTrue();
        Lesson strange = new Lesson("a", "lifepath:skill_xp", "lifepath:mining", 1);
        strange.setConditions(List.of(new DialogueCondition(DialogueCondition.Type.QUEST_STATUS, "a:gone", "==", "COMPLETED")));
        npc.getTrainer().setLessons(List.of(strange));
        assertThat(check(npc).hasWarnings()).as("asks for a quest that is not there").isTrue();
    }

    @Test
    void limits() {
        Lesson lesson = new Lesson("a", "x:y", "x:z", 1);
        assertThatThrownBy(() -> lesson.setAmount(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> lesson.setPrice(-1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TrainerRole().setLessons(Collections.nCopies(33, lesson)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(TrainerRole.newId()).isNotEqualTo(TrainerRole.newId());
    }

    @Test
    void whatAPlayerHadIsSavedAndCopied() {
        var player = new PlayerProgression(UUID.randomUUID());
        player.getLessons().put(BRAKKA, new HashMap<>(Map.of("deep", new LessonRecord(2, 500))));
        var read = RoleSerde.fromJson(RoleSerde.toJson(player), PlayerProgression.class).orElseThrow();
        assertThat(read.getLessons()).isEqualTo(player.getLessons());
        var copy = player.copy();
        player.getLessons().get(BRAKKA).put("deep", new LessonRecord(3, 900));
        assertThat(copy.getLessons().get(BRAKKA).get("deep").times()).isEqualTo(2);
        player.restoreFrom(copy);
        assertThat(player.getLessons().get(BRAKKA).get("deep").times()).isEqualTo(2);
    }
}
