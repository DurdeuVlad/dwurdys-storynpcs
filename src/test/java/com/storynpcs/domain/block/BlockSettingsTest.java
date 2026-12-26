package com.storynpcs.domain.block;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BlockSettingsTest {

    @ParameterizedTest
    @EnumSource(BlockKind.class)
    void freshSettingsComeBackAsTheyWere(BlockKind kind) {
        String json = BlockKind.write(kind.fresh());
        assertThat(BlockKind.write(kind.read(json))).isEqualTo(json);
        assertThat(kind.read("{}")).isInstanceOf(kind.fresh().getClass());
    }

    @Test
    void everythingAnAuthorSetsIsKept() {
        var border = new BorderSettings();
        border.setWidth(5);
        border.setHeight(20);
        border.setMessage("  Halt!  ");
        border.setConditions(List.of(new DialogueCondition(
                DialogueCondition.Type.QUEST_STATUS, "storynpcs:gate", "==", "COMPLETED")));
        var read = (BorderSettings) BlockKind.BORDER.read(BlockKind.write(border));
        assertThat(read.getWidth()).isEqualTo(5);
        assertThat(read.getHeight()).isEqualTo(20);
        assertThat(read.getMessage()).isEqualTo("Halt!");
        assertThat(read.getConditions()).singleElement()
                .satisfies(condition -> assertThat(condition.getTarget()).isEqualTo("storynpcs:gate"));
    }

    @Test
    void whatANewerVersionAddedIsSkipped() {
        var place = (LocationSettings) BlockKind.QUEST_LOCATION.read("{\"name\":\"Mill\",\"later\":[1]}");
        assertThat(place.getName()).isEqualTo("Mill");
    }

    @Test
    void unusableValuesAreRefusedWithTheReason() {
        assertThatThrownBy(() -> BlockKind.BORDER.read("{\"height\":0}"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("the height must be from 1 to 256");
        assertThatThrownBy(() -> BlockKind.COPY_BLOCK.read("{\"name\":\"../escape\"}"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("small letters");
        assertThatThrownBy(() -> BlockKind.BORDER.read("not json")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> BlockKind.BORDER.read("null")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ScriptedSettings().setScripts(
                Collections.nCopies(9, NamespacedId.of("storynpcs:lamp")))).hasMessageContaining("more than 8");
        assertThatThrownBy(() -> new RedstoneSettings().setConditions(Collections.singletonList(null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aPlaceGoesByItsNameWhateverTheCapitals() {
        var place = new LocationSettings();
        assertThat(place.isCalled("")).isFalse();
        place.setName("Old Mill");
        assertThat(place.isCalled(" old mill ")).isTrue();
        assertThat(place.isCalled("old")).isFalse();
        assertThat(place.isCalled(null)).isFalse();
    }

    @Test
    void theSignalStaysLongerThanItTakesToStart() {
        var redstone = new RedstoneSettings();
        assertThat(redstone.reaches(12, 0, 0, false)).isTrue();
        assertThat(redstone.reaches(13, 0, 0, false)).isFalse();
        assertThat(redstone.reaches(13, 0, 0, true)).isTrue();
        assertThat(redstone.reaches(21, 0, 0, true)).isFalse();
        redstone.setOffDistance(5); // nearer than where it starts: it would flicker
        assertThat(redstone.reaches(11, 0, 0, true)).isTrue();
        redstone.setBox(true);
        assertThat(redstone.reaches(12, 4, 12, false)).isTrue();
        assertThat(redstone.reaches(0, 5, 0, false)).isFalse();
    }
}
