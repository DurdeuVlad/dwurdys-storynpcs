package com.storynpcs.editor.block;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.block.BuilderBlockEntity;
import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.BlockSettings;
import com.storynpcs.domain.block.BoardSettings;
import com.storynpcs.domain.block.BorderSettings;
import com.storynpcs.domain.block.BuilderSettings;
import com.storynpcs.domain.block.DoorSettings;
import com.storynpcs.domain.block.LocationSettings;
import com.storynpcs.domain.block.RankingSettings;
import com.storynpcs.domain.block.RedstoneSettings;
import com.storynpcs.domain.block.ScriptedSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.ranking.RankingBy;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.form.FormTexts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BlockFormTest {

    private static final List<DialogueCondition> DAY =
            List.of(new DialogueCondition(DialogueCondition.Type.values()[0], "storynpcs:a", "==", ""));

    private static BlockForm form(BlockSettings settings) {
        return new BlockForm(kindOf(settings), BlockKind.write(settings), "", null);
    }

    private static BlockKind kindOf(BlockSettings settings) {
        for (BlockKind kind : BlockKind.values()) if (kind.fresh().getClass() == settings.getClass()) return kind;
        throw new IllegalArgumentException(settings.toString());
    }

    private static List<BlockSettings> variants() {
        List<BlockSettings> all = new ArrayList<>();
        for (BlockKind kind : BlockKind.values()) all.add(kind.fresh());
        var redstone = new RedstoneSettings();
        redstone.setBox(true);
        redstone.setConditions(DAY);
        var border = new BorderSettings();
        border.setConditions(DAY);
        var location = new LocationSettings();
        location.setName("mill");
        var scripted = new ScriptedSettings();
        scripted.setScripts(List.of(NamespacedId.of("storynpcs:a")));
        var door = new DoorSettings();
        door.setConditions(DAY);
        door.setScripts(List.of(NamespacedId.of("storynpcs:a")));
        all.addAll(List.of(redstone, border, location, scripted, door));
        for (var by : RankingBy.values()) {
            var ranking = new RankingSettings();
            ranking.setBy(by);
            all.add(ranking);
        }
        all.add(new BoardSettings());
        for (var start : BuilderSettings.Start.values()) {
            var builder = new BuilderSettings();
            builder.setStart(start);
            builder.setBuilder(BuilderSettings.Builder.NPCS);
            all.add(builder);
        }
        return all;
    }

    @Test
    @DisplayName("Every row, state and answer has an English text that fits")
    void everyTextExists() throws IOException {
        Map<String, String> english = new ObjectMapper().readValue(
                Path.of("src/main/resources/assets/storynpcs/lang/en_us.json").toFile(), new TypeReference<>() {});
        var texts = new FormTexts(english, 270);
        for (BlockSettings settings : variants()) {
            texts.exists(form(settings).about());
            var ids = new HashSet<String>();
            for (FormField field : form(settings).fields(true)) {
                assertThat(ids.add(field.id())).as("one row called " + field.id()).isTrue();
                texts.check(field, 115);
            }
        }
        for (String block : List.of("mailbox", "carpentry_bench", "redstone_block", "border", "quest_location",
                "copy_block", "builder_block", "scripted_block", "scripted_door", "ranking_board", "board_part",
                "quest_board")) {
            assertThat(english).containsKey("block.storynpcs." + block);
        }
        List<String> states = new ArrayList<>(List.of("status.unread", "status.builder.for_npcs", "result.saved",
                "result.copied", "result.building", "result.no_permission", "result.gone", "result.refused",
                "result.copy_no_name", "result.copy_exists", "result.copy_too_large", "result.copy_outside",
                "result.copy_not_loaded", "result.copy_failed"));
        for (String state : List.of("incomplete", "gone", "turned_off", "nobody")) states.add("status.ranking." + state);
        for (String state : List.of("none", "gone", "closed", "turned_off")) states.add("status.quest_board." + state);
        for (var state : BuilderBlockEntity.State.values()) states.add("status.builder." + lower(state));
        for (var problem : BuilderBlockEntity.Problem.values()) {
            if (problem == BuilderBlockEntity.Problem.NONE) continue;
            states.add("status.problem." + lower(problem));
            states.add("result.problem." + lower(problem));
        }
        states.forEach(state -> texts.exists(FormText.of("block." + state)));
        assertThat(texts.missing()).isEmpty();
        assertThat(texts.tooWide()).isEmpty();
    }

    @Test
    void aBoardForgetsATargetThatMeansNothingToWhatItRanksByNow() {
        var ranking = new RankingSettings();
        ranking.setBy(RankingBy.NPC_DEFEATS);
        ranking.setTarget("storynpcs:goblin_chief");
        var form = form(ranking);
        set(form, "block.ranking.by", "BOSS_DROPS");
        assertThat(((RankingSettings) form.settings()).getTarget()).as("the same NPC").isEqualTo("storynpcs:goblin_chief");
        set(form, "block.ranking.by", "SCORE");
        assertThat(((RankingSettings) form.settings()).getTarget()).isEmpty();
        assertThat(form.problems()).as("an objective has to be named").hasSize(1);
        set(form, "block.ranking.lowest", "true");
        assertThat(form.fields(true)).noneMatch(field -> field.id().equals("block.ranking.period"));
    }

    private static void set(BlockForm form, String row, String value) {
        form.set(form.fields(true).stream().filter(field -> field.id().equals(row)).findFirst().orElseThrow(), value);
    }

    private static String lower(Enum<?> value) { return value.name().toLowerCase(Locale.ROOT); }

    @Test
    void savingEndsWithTheAnswerToTheLastRequest() {
        var form = form(new RedstoneSettings());
        assertThat(form.isDirty()).isFalse();
        ((RedstoneSettings) form.settings()).setOnDistance(5);
        assertThat(form.isDirty()).isTrue();
        var sent = form.submit("SAVE");
        assertThat(form.isSaving()).isTrue();
        assertThat(form.onResult(UUID.randomUUID(), true, "")).isFalse();
        assertThat(form.isSaving()).isTrue();
        ((RedstoneSettings) form.settings()).setOffDistance(9);
        assertThat(form.onResult(sent.requestId(), true, "unread")).isTrue();
        assertThat(form.isSaving()).isFalse();
        assertThat(form.isDirty()).as("changed after sending").isTrue();
        assertThat(form.status()).isNotNull();
    }

    @Test
    void aRefusedChangeStaysUnsaved() {
        var form = form(new DoorSettings());
        ((DoorSettings) form.settings()).setCloseAfter(3);
        form.onResult(form.submit("SAVE").requestId(), false, "");
        assertThat(form.isDirty()).isTrue();
    }

    @Test
    void aPlaceNeedsAName() {
        assertThat(form(new LocationSettings()).problems()).extracting(p -> p.field().id())
                .containsExactly("block.location.name");
        var named = new LocationSettings();
        named.setName("mill");
        assertThat(form(named).problems()).isEmpty();
    }
}
