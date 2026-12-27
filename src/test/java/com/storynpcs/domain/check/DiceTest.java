package com.storynpcs.domain.check;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class DiceTest {

    @ParameterizedTest
    @CsvSource({"1d20, 1d20", "d6, 1d6", "' 2D6 ', 2d6", "10d100, 10d100", "none, none", "NONE, none"})
    void read(String text, String dice) { assertThat(Dice.parse(text)).hasValueSatisfying(one -> assertThat(one).hasToString(dice)); }

    @ParameterizedTest
    @ValueSource(strings = {"", "20", "1d", "0d6", "1d1", "11d6", "1d101", "-1d6", "1d6+2", "0d0", "dice"})
    void refused(String text) { assertThat(Dice.parse(text)).isEmpty(); }

    @ParameterizedTest
    @DisplayName("The chance is that of the table in the guide")
    @CsvSource({"5, 0, 80", "10, 0, 55", "15, 0, 30", "20, 0, 5", "5, 5, 95", "10, 5, 80", "15, 5, 55", "20, 5, 30", "12, 3, 60",
            "100, 0, 5", "1, 50, 95"})
    void twenty(int difficulty, int bonus, int percent) {
        assertThat(Dice.D20.percent(bonus, difficulty, true)).isEqualTo(percent);
    }

    @Test
    @DisplayName("Without the rule of the best and the worst roll, a check can be certain")
    void certain() {
        assertThat(Dice.D20.percent(0, 21, false)).isZero();
        assertThat(Dice.D20.percent(20, 21, false)).isEqualTo(100);
        assertThat(new Dice(10, 100).percent(0, 1000, true)).as("possible, so not called 0").isEqualTo(1);
    }

    @Test
    @DisplayName("Without dice only the bonus counts")
    void none() {
        assertThat(Dice.NONE.percent(4, 5, true)).isZero();
        assertThat(Dice.NONE.percent(5, 5, true)).isEqualTo(100);
        assertThat(Dice.NONE.passes(new int[0], 5, 5, true)).isTrue();
        assertThat(Dice.NONE.passes(new int[0], 4, 5, true)).isFalse();
        assertThat(Dice.NONE.roll(sides -> { throw new AssertionError("nothing is rolled"); })).isEmpty();
    }

    @ParameterizedTest
    @DisplayName("The chance is how many of all rolls succeed")
    @CsvSource({"1, 20, 3, 12, true", "2, 6, 1, 9, true", "2, 6, -2, 4, false", "3, 6, 0, 18, true", "2, 6, 50, 3, true"})
    void everyRoll(int count, int sides, int bonus, int difficulty, boolean extremes) {
        Dice dice = new Dice(count, sides);
        int all = (int) Math.pow(sides, count);
        int passed = 0;
        for (int i = 0; i < all; i++) {
            int[] left = {i};
            int[] faces = dice.roll(below -> { int face = left[0] % below; left[0] /= below; return face; });
            if (dice.passes(faces, bonus, difficulty, extremes)) passed++;
        }
        assertThat(dice.chance(bonus, difficulty, extremes)).isCloseTo((double) passed / all, org.assertj.core.data.Offset.offset(1e-9));
    }
}
