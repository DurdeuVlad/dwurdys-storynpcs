package com.storynpcs.editor.quest;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormTexts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PartFormTest {

    private static final Aim AIM = new Aim() {
        @Override public String place() { return "minecraft:overworld@1,64,2"; }
        @Override public String block() { return "minecraft:overworld@3,65,4"; }
    };

    private static PartForm<QuestObjective> step(QuestObjective step) { return PartForm.of(step, EditorCatalog.EMPTY, AIM); }

    private static FormField row(PartForm<?> form, String id) {
        return form.fields(true).stream().filter(row -> row.id().equals(id)).findFirst().orElseThrow();
    }

    private static boolean has(PartForm<?> form, String id) {
        return form.fields(true).stream().anyMatch(row -> row.id().equals(id));
    }

    private static boolean set(PartForm<?> form, String id, String value) { return form.set(row(form, id), value); }

    private static String problem(PartForm<?> form) { return form.problem() == null ? null : form.problem().field().id(); }

    @Test
    @DisplayName("A new step only needs whom to defeat")
    void newStep() {
        var form = step(null);
        assertThat(problem(form)).isEqualTo("step.target");
        set(form, "step.target", "faction:storynpcs:bandits");
        assertThat(problem(form)).isNull();
        assertThat(form.result().getTarget()).isEqualTo("faction:storynpcs:bandits");
        assertThat(form.result().getRequiredCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("Nothing chosen means any item to make, catch or upgrade and any block to use")
    void anything() {
        var form = step(null);
        for (String type : new String[]{"CRAFT_ITEM", "FISH_ITEM", "USE_BLOCK", "UPGRADE_ITEM"}) {
            set(form, "step.type", type);
            assertThat(form.result().getTarget()).as(type).isEqualTo("*");
            set(form, "step.target", "minecraft:bell");
            set(form, "step.target", "");
            assertThat(problem(form)).as(type).isNull();
            assertThat(form.result().getTarget()).as(type).isEqualTo("*");
            assertThat(form.value(row(form, "step.target"))).isEmpty();
        }
    }

    @Test
    @DisplayName("Looking through the types loses no target and leaves nothing behind that the type does not have")
    void changingTheType() {
        var saved = new QuestObjective("wood", QuestObjective.Type.COLLECT_ITEM, "minecraft:stick", 4);
        saved.setItemData("{\"minecraft:custom_name\":\"\\\"Wand\\\"\"}");
        saved.setConsume(true);
        var form = step(saved);
        set(form, "step.type", "CRAFT_ITEM");
        assertThat(form.result().isConsume()).isFalse();
        assertThat(form.result().getItemData()).isEmpty();
        set(form, "step.region", "storynpcs:woods");
        set(form, "step.type", "COLLECT_ITEM");
        assertThat(form.result().getRegion()).isEmpty();
        assertThat(form.result().getTarget()).isEqualTo("minecraft:stick");
        assertThat(form.result().getItemData()).contains("Wand");
        assertThat(form.result().getId()).isEqualTo("wood");
        assertThat(saved.isConsume()).as("the saved step is untouched").isTrue();
    }

    @Test
    @DisplayName("A button takes the place where the author stands, or the block they look at")
    void takenFromTheWorld() {
        var form = step(null);
        set(form, "step.type", "VISIT_LOCATION");
        row(form, "step.target").sides().getFirst().run().run();
        assertThat(form.result().getTarget()).isEqualTo("minecraft:overworld@1,64,2");
        set(form, "step.type", "USE_BLOCK");
        row(form, "step.target").sides().getFirst().run().run();
        assertThat(form.result().getTarget()).isEqualTo("minecraft:overworld@3,65,4");
        assertThat(problem(form)).isNull();
    }

    @Test
    @DisplayName("The list also takes what is typed when the step can count it")
    void typedTargets() {
        var form = step(null);
        assertThat(row(form, "step.target").accepts().test("#minecraft:skeletons")).isTrue();
        assertThat(row(form, "step.target").accepts().test("some wolves")).isFalse();
        set(form, "step.type", "VISIT_LOCATION");
        assertThat(row(form, "step.target").accepts().test("10,64,-20")).isTrue();
        assertThat(row(form, "step.target").accepts().test("structure:#village")).isTrue();
        set(form, "step.type", "USE_BLOCK");
        assertThat(row(form, "step.target").accepts().test("#beds")).isTrue();
        assertThat(row(form, "step.target").accepts().test("10,64,-20")).isTrue();
    }

    @Test
    @DisplayName("An escort needs somebody and a place, and leaves nothing behind for other types")
    void escort() {
        var form = step(null);
        set(form, "step.count", "7");
        set(form, "step.type", "ESCORT_NPC");
        assertThat(has(form, "step.count")).isFalse();
        assertThat(has(form, "step.ambushes")).as("nobody attacks yet").isFalse();
        set(form, "step.target", "storynpcs:mira");
        assertThat(problem(form)).isEqualTo("step.destination");
        row(form, "step.destination").sides().getFirst().run().run();
        assertThat(problem(form)).isNull();
        set(form, "step.enemies.0", "minecraft:wolf");
        set(form, "step.enemies.1", "storynpcs:bandit");
        set(form, "step.enemy_count", "5");
        set(form, "step.ambushes", "2");
        QuestObjective escort = form.result();
        assertThat(escort.getRequiredCount()).isEqualTo(1);
        assertThat(escort.getDestination()).isEqualTo("minecraft:overworld@1,64,2");
        assertThat(escort.getEnemies()).containsExactly("minecraft:wolf", "storynpcs:bandit");
        assertThat(escort.getEnemyCount()).isEqualTo(5);
        assertThat(escort.getAmbushes()).isEqualTo(2);

        Map<String, Object> plain = new ObjectMapper().convertValue(
                new QuestObjective("a", QuestObjective.Type.KILL_ENTITY, "minecraft:husk", 1), new TypeReference<>() {});
        assertThat(plain).as("files of other steps say nothing about it")
                .doesNotContainKeys("enemies", "enemyCount", "ambushes", "destination");

        set(form, "step.type", "DEFEND");
        assertThat(form.result().getDestination()).isEmpty();
        assertThat(form.result().getEnemies()).hasSize(2);
        assertThat(row(form, "step.target").accepts().test("10,64,-20")).isTrue();
        assertThat(row(form, "step.target").accepts().test("biome:desert")).as("no place to stand and wait").isFalse();
        set(form, "step.type", "TALK_TO_NPC");
        assertThat(form.result().getEnemies()).isEmpty();
    }

    @Test
    @DisplayName("A reward keeps its chance and choice, and a sure one leaves them out")
    void reward() {
        var form = PartForm.of((QuestReward) null, EditorCatalog.EMPTY);
        assertThat(problem(form)).isEqualTo("reward.target");
        set(form, "reward.target", "minecraft:diamond");
        set(form, "reward.chance", "101");
        assertThat(problem(form)).isEqualTo("reward.chance");
        set(form, "reward.chance", "25");
        set(form, "reward.pick", "true");
        assertThat(problem(form)).isNull();
        assertThat(form.result().getChance()).isEqualTo(25);
        assertThat(form.result().isPick()).isTrue();
        set(form, "reward.type", "EXPERIENCE");
        assertThat(has(form, "reward.target")).isFalse();
        assertThat(form.result().getTarget()).isEqualTo("xp");
        set(form, "reward.type", "ITEM");
        assertThat(form.result().getTarget()).isEqualTo("minecraft:diamond");
        set(form, "reward.amount", "5");
        set(form, "reward.type", "TITLE");
        assertThat(problem(form)).isEqualTo("reward.target");
        set(form, "reward.target", "storynpcs:goblinbane");
        assertThat(problem(form)).isNull();
        assertThat(has(form, "reward.amount")).as("one title is enough").isFalse();
        assertThat(form.result().getAmount()).isEqualTo(1);
    }

    @Test
    @DisplayName("A command keeps the item data that is part of it")
    void command() {
        var form = PartForm.of((QuestReward) null, EditorCatalog.EMPTY);
        set(form, "reward.type", "COMMAND");
        set(form, "reward.target", "give %player% stick{a:1}");
        assertThat(form.result().getTarget()).isEqualTo("give %player% stick{a:1}");
        assertThat(form.result().getItemData()).isEmpty();
    }

    @Test
    @DisplayName("Every row of every type has an English text that fits")
    void everyTextExists() throws IOException {
        Map<String, String> english = new ObjectMapper().readValue(
                Path.of("src/main/resources/assets/storynpcs/lang/en_us.json").toFile(), new TypeReference<>() {});
        var texts = new FormTexts(english);
        var step = step(null);
        for (var type : QuestObjective.Type.values()) {
            set(step, "step.type", type.name());
            check(step, texts);
        }
        var reward = PartForm.of((QuestReward) null, EditorCatalog.EMPTY);
        for (var type : QuestReward.Type.values()) {
            if (type == QuestReward.Type.CUSTOM) continue;
            set(reward, "reward.type", type.name());
            check(reward, texts);
        }
        assertThat(texts.missing()).isEmpty();
        assertThat(texts.tooWide()).isEmpty();
    }

    private static void check(PartForm<?> form, FormTexts texts) {
        var ids = new HashSet<String>();
        for (FormField field : form.fields(true)) {
            assertThat(ids.add(field.id())).as("one row called " + field.id()).isTrue();
            texts.check(field, 120);
        }
    }
}
