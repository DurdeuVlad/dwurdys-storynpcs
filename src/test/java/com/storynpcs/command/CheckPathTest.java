package com.storynpcs.command;

import com.storynpcs.domain.check.CheckBonus;
import com.storynpcs.domain.check.SkillCheck;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CheckPathTest {

    private static final SkillCheck CHARM = new SkillCheck(NamespacedId.of("storynpcs:charm"), "Charm");

    private static CheckBonus bonus(String text) {
        SkillCheck check = CheckPath.add(CHARM, "bonuses", text);
        assertThat(check.validate().getDiagnostics()).as(text).isEmpty();
        return check.getBonuses().getFirst();
    }

    @Test
    @DisplayName("A bonus is written in a few words")
    void shortWords() {
        assertThat(bonus("+2").getAmount()).isEqualTo(2);
        assertThat(bonus("-3").getFrom()).isNull();
        CheckBonus level = bonus("1 per 5 level most 5");
        assertThat(level).returns(DialogueCondition.Type.LEVEL, CheckBonus::getFrom).returns(5, CheckBonus::getPer).returns(5, CheckBonus::getMost);
        CheckBonus lore = bonus("1 per 10 lifepath:skill_level lifepath:scholarship");
        assertThat(lore).returns(DialogueCondition.Type.CUSTOM, CheckBonus::getFrom).returns("lifepath:skill_level", CheckBonus::getCustomType)
                .returns("lifepath:scholarship", CheckBonus::getTarget);
        assertThat(bonus("1 faction_points town_guard per 500").getTarget()).isEqualTo("storynpcs:town_guard");
        assertThat(bonus("1 gear_level").getTarget()).isEqualTo("*");
        assertThat(bonus("1 gear_level iron_sword").getTarget()).isEqualTo("minecraft:iron_sword");
        assertThat(bonus("1 per 10 scoreboard charm_points").getTarget()).isEqualTo("charm_points");
    }

    @ParameterizedTest
    @ValueSource(strings = {"level", "1 per", "1 per 5", "1 quest_status a:b", "1 faction_points", "1 level a b", "one level"})
    void mistakes(String text) {
        assertThatThrownBy(() -> CheckPath.add(CHARM, "bonuses", text)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("No dice and the dice of the server are two different things")
    void dice() {
        SkillCheck none = CheckPath.set(CHARM, "dice", "none");
        assertThat(none.getDice()).isEqualTo("none");
        assertThat(CheckPath.set(none, "dice", "default").getDice()).isEmpty();
        assertThat(CheckPath.set(none, "dice", "2d6").getDice()).isEqualTo("2d6");
        assertThatThrownBy(() -> CheckPath.set(none, "dice", "7")).isInstanceOf(IllegalArgumentException.class);
        assertThat(CHARM.getDice()).isEmpty();
    }

    @Test
    void valuesAndSuggestions() {
        assertThat(CheckPath.set(CHARM, "color", "#FF0000").getColor()).isEqualTo(0xFF0000);
        SkillCheck two = CheckPath.add(CheckPath.add(CHARM, "bonuses", "1"), "bonuses", "2");
        assertThat(CheckPath.remove(two, "bonuses.1").getBonuses()).extracting(CheckBonus::getAmount).containsExactly(2);
        assertThat(CheckPath.set(two, "bonuses.2.amount", "7").getBonuses().getLast().getAmount()).isEqualTo(7);
        assertThat(CheckPath.suggest(two, "bonuses.")).containsExactly("bonuses.1", "bonuses.2");
        assertThat(CheckPath.suggestValues("dice", false)).contains("1d20", "none", "default");
        assertThat(CheckPath.suggestValues("bonuses", true)).contains("1 per 5 level most 5");
        assertThat(CheckPath.suggestValues("bonuses.1.from", false)).contains("faction_points");
    }
}
