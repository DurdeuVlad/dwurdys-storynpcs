package com.storynpcs.domain.quest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class GuideSpotTest {

    private static GuideSpot at(double x, double y, double z) {
        return GuideSpot.npc("minecraft:overworld", x, y, z);
    }

    /** Yaw as the game counts it: 0 south (+z), 90 west (-x), 180 north, -90 east. */
    @ParameterizedTest
    @CsvSource({
            "0, 10, 0, 0", "0, -10, 0, -180", "-10, 0, 0, 90", "10, 0, 0, -90",
            "10, 0, -90, 0", "10, 0, 270, 0", "0, 10, 720, 0", "-10, 0, 180, -90", "-10, 10, 0, 45"})
    void arrowTurnsTowardsTheSpot(double x, double z, float yaw, float expected) {
        assertThat(at(x, 0, z).turnFrom(0, 0, yaw)).isCloseTo(expected, within(0.01F));
    }

    @Test
    void heightCountsOnlyWhenItIsMostOfTheWay() {
        assertThat(at(3, 20, 0).overhead(0, 0, 0)).isEqualTo(1);
        assertThat(at(3, -20, 0).overhead(0, 0, 0)).isEqualTo(-1);
        assertThat(at(100, -20, 0).overhead(0, 0, 0)).isZero();
        assertThat(at(1, 3, 0).overhead(0, 0, 0)).isZero();
    }

    @Test
    void reachedWithinItsRadius() {
        assertThat(at(2, 0, 0).isReached(0, 0, 0)).isTrue();
        assertThat(at(4, 0, 0).isReached(0, 0, 0)).isFalse();
        assertThat(new GuideSpot(null, 0, 0, 0, 8).isIn("minecraft:overworld")).isTrue();
    }
}
