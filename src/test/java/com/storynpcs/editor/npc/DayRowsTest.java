package com.storynpcs.editor.npc;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDefinitionSerde;
import com.storynpcs.domain.routine.Activity;
import com.storynpcs.domain.routine.RoutinePlace;
import com.storynpcs.domain.routine.RoutineStep;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormTexts;
import com.storynpcs.editor.world.Spot;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DayRowsTest {

    private final NpcDefinition npc = new NpcDefinition(NamespacedId.of("storynpcs", "maren"), "Maren");
    private final NpcForm form = new NpcForm(npc, EditorCatalog.EMPTY);

    private List<FormField> rows() { return form.fields(FormSection.DAY, true); }

    private FormField row(String id) {
        return rows().stream().filter(field -> field.id().equals(id)).findFirst().orElse(null);
    }

    private RoutineStep step(int number) { return npc.getRoutine().getSteps().get(number); }

    @Test
    @DisplayName("Turning it on gives a usual day, turning it off keeps it for later")
    void onAndOff() {
        assertThat(rows()).hasSize(2);
        form.set(row("day.enabled"), "true");
        assertThat(npc.getRoutine().getSteps()).hasSize(3);
        form.set(row("day.enabled"), "false");
        assertThat(npc.getRoutine().getSteps()).hasSize(3);
        assertThat(rows()).hasSize(2);
    }

    @Test
    @DisplayName("Looking at a part of the day changes nothing in the file")
    void untouched() {
        form.set(row("day.enabled"), "true");
        String before = NpcDefinitionSerde.toJson(npc);
        for (int i = 0; i < 3; i++) {
            row("day." + i).run().run();
            for (FormField field : rows()) {
                if (field.holdsValue()) assertThat(form.set(field, form.value(field))).as(field.id()).isTrue();
            }
        }
        assertThat(NpcDefinitionSerde.toJson(npc)).isEqualTo(before);
    }

    @Test
    @DisplayName("The tavern: where the author stands, in a skin and with a mug of its own")
    void tavern() {
        form.setHere(() -> new Spot("minecraft:overworld", 1.5, 64, -3.5, 90));
        form.set(row("day.enabled"), "true");
        row("day.1").run().run();
        row("day.1.place").sides().get(0).run().run();
        assertThat(step(1).getPlace()).isEqualTo(new RoutinePlace(1.5, 64, -3.5, 90F));
        assertThat(form.set(row("day.1.place"), "2 65 3")).isTrue();
        assertThat(step(1).getPlace()).as("it still looks the same way").isEqualTo(new RoutinePlace(2, 65, 3, 90F));
        assertThat(form.set(row("day.1.place"), "")).isTrue();
        assertThat(step(1).getPlace()).isNull();
        assertThat(form.set(row("day.1.at"), "later")).isFalse();
        assertThat(form.set(row("day.1.at"), "19:30")).isTrue();
        assertThat(form.set(row("day.1.days"), "7, 6")).isTrue();
        assertThat(step(1).getDays()).containsExactly(6, 7);
        assertThat(form.set(row("day.1.hand"), "minecraft:honey_bottle")).isTrue();
        assertThat(step(1).getLook().getEquipment()).hasSize(1);
        form.set(row("day.1.hand"), "");
        assertThat(step(1).getLook()).as("what changes nothing is not kept").isNull();
        form.set(row("day.1.lines.0"), "Cheers!");
        form.set(row("day.1.lines.1"), "Another one!");
        assertThat(step(1).getLines()).containsExactly("Cheers!", "Another one!");
        npc.getRoutine().validate();
    }

    @Test
    @DisplayName("Parts of the day can be added, changed and taken out")
    void addAndRemove() {
        form.set(row("day.enabled"), "true");
        row("day.add").run().run();
        assertThat(row("day.3.do")).as("the new one is open").isNotNull();
        form.set(row("day.3.do"), "WANDER");
        assertThat(step(3).getActivity()).isEqualTo(Activity.WANDER);
        form.set(row("day.3.range"), "20");
        assertThat(step(3).getRadius()).isEqualTo(20);
        form.set(row("day.3.do"), "SLEEP");
        assertThat(step(3).getRadius()).as("a radius means something else for a bed").isNull();
        for (int i = 0; i < 4; i++) row("day.0").remove().run();
        assertThat(row("day.usual")).isNotNull();
    }

    @Test
    @DisplayName("Every row has its text, fits and takes its own value")
    void texts() throws IOException {
        Map<String, String> english = new ObjectMapper().readValue(
                Path.of("src/main/resources/assets/storynpcs/lang/en_us.json").toFile(), new TypeReference<>() {});
        var texts = new FormTexts(english);
        check(texts);
        form.set(row("day.enabled"), "true");
        npc.getRoutine().setSteps(java.util.Arrays.stream(Activity.values()).map(one -> {
            RoutineStep step = new RoutineStep("12:00", one);
            if (one == Activity.STAND) step.setPlace(new RoutinePlace(1.5, 64, 2.5, 0F));
            return step;
        }).toList());
        form.setHere(() -> new Spot("minecraft:overworld", 0, 0, 0, 0));
        for (int i = 0; i < Activity.values().length; i++) {
            row("day." + i).run().run();
            check(texts);
        }
        assertThat(texts.missing()).isEmpty();
        assertThat(texts.tooWide()).isEmpty();
    }

    private void check(FormTexts texts) {
        var ids = new HashSet<String>();
        for (FormField field : rows()) {
            assertThat(ids.add(field.id())).as(field.id()).isTrue();
            texts.check(field, 88);
        }
    }
}
