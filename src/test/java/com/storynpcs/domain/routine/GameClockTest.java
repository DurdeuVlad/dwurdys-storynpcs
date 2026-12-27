package com.storynpcs.domain.routine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class GameClockTest {

    @ParameterizedTest
    @CsvSource({"06:00, 0", "8:00, 2000", "12:00, 6000", "18:00, 12000", "22:00, 16000", "00:00, 18000", "05:59, 23983"})
    @DisplayName("The day of the game begins at six")
    void ticks(String time, int tick) {
        assertThat(GameClock.tick(GameClock.parse(time).orElseThrow())).isEqualTo(tick);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "8", "25:00", "18:60", "noon", "-1:00"})
    @DisplayName("What is no time is not guessed")
    void noTime(String text) { assertThat(GameClock.parse(text)).isEmpty(); }

    @Test
    @DisplayName("Players read whole minutes")
    void shows() {
        assertThat(GameClock.show(0)).isEqualTo("06:00");
        assertThat(GameClock.show(16_000 + 5 * 24_000L)).isEqualTo("22:00");
        assertThat(GameClock.show(18_500)).isEqualTo("00:30");
    }

    @Test
    @DisplayName("A span can go past midnight, and its end is not part of it")
    void spans() {
        GameClock.Span night = GameClock.Span.parse("22:00..6:00").orElseThrow();
        assertThat(night.contains(16_000)).isTrue();
        assertThat(night.contains(23_999 + 24_000)).isTrue();
        assertThat(night.contains(24_000)).isFalse();
        assertThat(night.contains(15_999)).isFalse();
        assertThat(GameClock.Span.parse("18:00..18:00")).isEmpty();
        assertThat(GameClock.Span.parse("18:00-22:00")).isEmpty();
        assertThat(GameClock.Span.parse("NIGHT")).isEmpty();
    }
}
