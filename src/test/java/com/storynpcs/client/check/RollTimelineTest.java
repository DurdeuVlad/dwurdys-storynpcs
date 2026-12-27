package com.storynpcs.client.check;

import com.storynpcs.service.CheckRoll;
import com.storynpcs.service.CheckTag;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RollTimelineTest {

    private static CheckRoll roll(Integer... faces) {
        return new CheckRoll(Component.literal("Charm"), 0xFFFFFF, 20, List.of(faces), 3, List.of(), 12, true, false);
    }

    @Test
    @DisplayName("The dice turn, show no result before they lie still, and then keep it")
    void rolls() {
        RollTimeline time = new RollTimeline(roll(14, 2), 1000, true);
        for (long now = 1000; now < 1000 + RollTimeline.ROLL_MS; now += 16) {
            assertThat(time.hasLanded(now)).isFalse();
            assertThat(time.faces(now)).hasSize(2).allMatch(face -> face >= 1 && face <= 20);
            assertThat(time.faces(now).get(0)).isNotEqualTo(14);
            assertThat(time.faces(now).get(1)).isNotEqualTo(2);
        }
        long landed = 1000 + RollTimeline.ROLL_MS;
        assertThat(time.faces(landed)).containsExactly(14, 2);
        assertThat(time.isCovering(landed)).isTrue();
        assertThat(time.isCovering(landed + RollTimeline.LOOK_MS)).isFalse();
        assertThat(time.isShown(landed + RollTimeline.LOOK_MS)).isTrue();
        assertThat(time.isShown(landed + RollTimeline.STAY_MS)).isFalse();
    }

    @Test
    @DisplayName("One click lets them land, the next goes on")
    void skipped() {
        RollTimeline time = new RollTimeline(roll(14), 0, true);
        time.skip(10);
        assertThat(time.hasLanded(10)).isTrue();
        assertThat(time.isCovering(10)).isTrue();
        time.skip(20);
        assertThat(time.isCovering(20)).isFalse();
    }

    @Test
    @DisplayName("Nobody waits who turned the dice off, or where there are none")
    void withoutDice() {
        assertThat(new RollTimeline(roll(14), 0, false).isCovering(0)).isFalse();
        RollTimeline none = new RollTimeline(roll(), 0, true);
        assertThat(none.hasLanded(0)).isTrue();
        assertThat(none.isCovering(0)).as("the result is still to be read").isTrue();
    }
}
