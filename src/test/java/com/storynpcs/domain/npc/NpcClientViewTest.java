package com.storynpcs.domain.npc;

import com.storynpcs.domain.common.NamespacedId;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class NpcClientViewTest {

    @Test
    void viewCarriesWhatTheRendererNeedsAndNothingElse() {
        NpcDefinition def = new NpcDefinition(NamespacedId.of("storynpcs:guard_captain"), "Captain Valerie");
        def.getDisplay().setTitle("Town Guard Commander");
        def.getDisplay().setSkinTexture("storynpcs:textures/entity/captain.png");
        def.setDialogueId(NamespacedId.of("storynpcs:captain_dialogue"));
        def.getStats().setMaxHealth(80.0);
        def.setMarks(List.of(new NpcMark(1, 0xFFFF00, "!")));

        String json = NpcClientView.toJson(def);
        NpcDefinition view = NpcClientView.fromJson(json).orElseThrow();

        assertThat(view.getId()).isEqualTo(def.getId());
        assertThat(view.getDisplay().getName()).isEqualTo("Captain Valerie");
        assertThat(view.getDisplay().getTitle()).isEqualTo("Town Guard Commander");
        assertThat(view.getDisplay().getSkinTexture()).isEqualTo("storynpcs:textures/entity/captain.png");
        assertThat(view.getMarks()).hasSize(1);
        // Server-only content never reaches clients.
        assertThat(view.getDialogueId()).isNull();
        assertThat(json).doesNotContain("captain_dialogue");
        assertThat(view.getStats().getMaxHealth()).isNotEqualTo(80.0);
        assertThat(json.length()).isLessThan(NpcClientView.MAX_JSON_LENGTH);
    }

    @Test
    void emptyOrNullGivesNoView() {
        assertThat(NpcClientView.toJson(null)).isEmpty();
        assertThat(NpcClientView.fromJson("")).isEmpty();
        assertThat(NpcClientView.fromJson(null)).isEmpty();
    }
}
