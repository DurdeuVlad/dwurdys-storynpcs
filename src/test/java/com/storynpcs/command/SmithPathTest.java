package com.storynpcs.command;

import com.storynpcs.domain.role.smith.BlacksmithRole;
import com.storynpcs.domain.role.smith.UpgradeCost;
import com.storynpcs.domain.role.smith.UpgradeStep;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SmithPathTest {

    @Test
    @DisplayName("Everything about a blacksmith can be changed with commands")
    void everything() {
        BlacksmithRole smith = SmithPath.set(new BlacksmithRole(), "maxLevel", "15");
        smith = SmithPath.set(smith, "takes", "chosen");
        smith = SmithPath.add(smith, "items", "#minecraft:swords");
        smith = SmithPath.set(smith, "failBonus", "0");
        smith = SmithPath.set(smith, "protection", "minecraft:nether_star 2");
        smith = SmithPath.add(smith, "steps", "10 25");
        smith = SmithPath.set(smith, "steps.4.onFail", "breaks");
        smith = SmithPath.set(smith, "steps.4.priceItem", "gold_ingot");
        smith = SmithPath.set(smith, "steps.4.price", "12");
        smith = SmithPath.add(smith, "steps.4.materials", "minecraft:diamond 3");
        smith = SmithPath.add(smith, "steps.4.conditions", "{type: LEVEL, target: PLAYER, operator: '>=', value: '30'}");
        assertThat(smith.getItems()).containsExactly("#minecraft:swords");
        assertThat(smith.getProtection()).isEqualTo(UpgradeCost.of("minecraft:nether_star", 2));
        UpgradeStep step = smith.stepTo(15).orElseThrow();
        assertThat(step.getFrom() + " " + step.getChance() + " " + step.getOnFail() + " " + step.getPrice() + " "
                + step.getPriceItem()).isEqualTo("10 25 BREAKS 12 minecraft:gold_ingot");
        assertThat(step.getMaterials()).containsExactly(UpgradeCost.of("minecraft:diamond", 3));
        assertThat(step.getConditions()).hasSize(1);
        assertThat(SmithPath.set(smith, "protection", "storynpcs:coin 1000000000").getProtection().count())
                .isEqualTo(1_000_000_000);
        assertThat(SmithPath.set(smith, "protection", "none").getProtection()).isNull();
    }

    @Test
    @DisplayName("The last step can be taken out, and the usual ones do not come back")
    void noSteps() {
        BlacksmithRole smith = new BlacksmithRole();
        for (int i = 0; i < 3; i++) smith = SmithPath.remove(smith, "steps.1");
        assertThat(smith.getSteps()).isEmpty();
        assertThat(SmithPath.set(smith, "maxLevel", "5").getSteps()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "maxLevel | 100 | 1 to 99", "steps.1.chance | 0 | 1 to 100", "steps.9.chance | 5 | only 3",
            "steps.1.luck | 5 | no 'steps.1.luck'", "takes | hats | takes", "steps.1.price | much | price"})
    @DisplayName("What cannot be is refused in words")
    void refuses(String path, String value, String says) {
        assertThatThrownBy(() -> SmithPath.set(new BlacksmithRole(), path, value))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(says);
    }

    @Test
    void suggestions() {
        assertThat(SmithPath.suggest(new BlacksmithRole(), "")).contains("maxLevel", "takes", "steps", "protection");
        assertThat(SmithPath.suggest(new BlacksmithRole(), "steps.")).containsExactly("steps.1", "steps.2", "steps.3");
        assertThat(SmithPath.suggest(new BlacksmithRole(), "steps.1.")).contains("steps.1.chance", "steps.1.onFail");
        assertThat(SmithPath.suggestValues("steps.1.onFail", false)).contains("nothing", "level_lost", "breaks");
        assertThat(SmithPath.suggestValues("steps.1.materials", true)).isNotEmpty();
    }
}
