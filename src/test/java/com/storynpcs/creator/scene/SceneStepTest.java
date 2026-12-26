package com.storynpcs.creator.scene;

import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.creator.scene.SceneStep.Action;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcInventory.ItemSlot;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.domain.npc.NpcPart;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.service.StoryNpcsApplicationService;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SceneStepTest {

    private static final NamespacedId MARA = NamespacedId.of("town:mara");
    private static final String SCENE = """
            schemaVersion: 1
            id: town:greeting
            steps:
              - {atSeconds: 2.5, npc: town:mara, do: walk, value: "10 64 -5"}
              - {atSeconds: 0, npc: town:mara, do: SAY, value: "Hello @player"}
              - {atSeconds: 4, npc: town:mara, do: equip, slot: RIGHT_HAND, value: minecraft:bread}
            """;

    private static String problem(Action action, String value) {
        return new SceneStep(1, MARA, action, value, null, null).problem();
    }

    @Test
    @DisplayName("A scene file with steps loads, is saved through the service and is the same afterwards")
    void saved(@TempDir Path files) {
        DefinitionRegistry registry = new DefinitionRegistry();
        ValidationResult result = new ValidationResult();
        SceneDefinition scene = new YamlDefinitionLoader(registry).loadScene(SCENE, "greeting.yaml", result);
        assertThat(result.hasErrors()).as(result.toString()).isFalse();
        assertThat(scene.getSteps()).extracting(SceneStep::tick).containsExactly(50L, 0L, 80L);

        DefinitionRegistry there = new DefinitionRegistry();
        var service = new StoryNpcsApplicationService(there, new ProgressionRepository(files),
                new EventPublisher());
        assertThat(service.saveScene(scene).hasErrors()).isFalse();
        assertThat(there.getScene(scene.getId()).orElseThrow().getSteps()).isEqualTo(scene.getSteps());
    }

    @Test
    @DisplayName("Steps that cannot work are refused with the reason")
    void problems() {
        assertThat(problem(Action.WALK, "~3 ~ ~2")).isNull();
        assertThat(problem(Action.WALK, "over there")).contains("place");
        assertThat(problem(Action.LOOK, "90")).isNull();
        assertThat(problem(Action.LOOK, "player")).isNull();
        assertThat(problem(Action.LOOK, "Mara")).isNotNull();
        assertThat(problem(Action.POSE, "sitting")).isNull();
        assertThat(problem(Action.POSE, "flying")).contains("SITTING");
        assertThat(problem(Action.EQUIP, "minecraft:bread")).contains("slot");
        assertThat(problem(Action.SIZE, "31")).isNotNull();
        assertThat(problem(Action.FOLLOW, "none")).isNull();
        assertThat(problem(Action.SAY, " ")).isNotNull();

        SceneDefinition late = new SceneDefinition();
        late.setId(NamespacedId.of("town:late"));
        late.setSteps(List.of(new SceneStep(400, MARA, Action.RESET, null, null, null)));
        assertThat(late.validate().hasErrors()).as("after the end of the scene").isTrue();
    }

    @Test
    @DisplayName("Whole numbers mean the middle of a block, ~ counts from the NPC")
    void places() {
        SceneStep step = new SceneStep(0, MARA, Action.WALK, "10 64 ~-2", null, null);
        assertThat(step.place(1.25, 70, 5.25)).containsExactly(10.5, 64, 3.25);
    }

    @Test
    @DisplayName("A part changes one NPC, survives saving and leaves the definition alone")
    void part() {
        NpcDefinition mara = new NpcDefinition(MARA, "Mara");
        mara.getInventory().equip(ItemSlot.HELMET, NpcItemStack.single(NamespacedId.of("minecraft:iron_helmet")));
        NpcPart part = new NpcPart();
        part.setPose(NpcAi.AnimationStance.SITTING);
        part.setFaction(NamespacedId.of("town:guards"));
        part.setSize(9);
        part.setEquipment(ItemSlot.HELMET, null);
        part.setEquipment(ItemSlot.RIGHT_HAND, NpcItemStack.single(NamespacedId.of("minecraft:bread")));
        part.setHome(1, 2, 3, 90);

        NpcPart loaded = NpcPart.fromJson(part.toJson());
        NpcDefinition played = loaded.playedBy(mara);
        assertThat(loaded.playedBy(mara)).isSameAs(played);
        assertThat(played.getAi().getAnimationStance()).isEqualTo(NpcAi.AnimationStance.SITTING);
        assertThat(played.getFactionId()).isEqualTo(NamespacedId.of("town:guards"));
        assertThat(played.getDisplay().getModelSize()).isEqualTo(9);
        assertThat(played.getInventory().getEquipment()).containsOnlyKeys(ItemSlot.RIGHT_HAND);
        assertThat(loaded.home()).containsExactly(1, 2, 3, 90);

        assertThat(mara.getDisplay().getModelSize()).isEqualTo(5);
        assertThat(mara.getInventory().getEquipment()).containsOnlyKeys(ItemSlot.HELMET);
        assertThat(NpcPart.fromJson("{broken")).isNull();
    }
}
