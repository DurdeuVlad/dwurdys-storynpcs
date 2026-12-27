package com.storynpcs.domain.quest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class QuestTimeTest {

    @ParameterizedTest
    @CsvSource({"0,0", "90,90", "1:30,90", "05:00,300", "1:00:00,3600", " 2:05 ,125", "24:00:00,86400"})
    void timesAsPeopleWriteThem(String text, int seconds) {
        assertThat(QuestTime.parse(text)).hasValue(seconds);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "soon", "-5", "1:75", "1:2:3:4", "24:00:01", "5m", "1:", "99999999999"})
    void everythingElseIsNoTime(String text) {
        assertThat(QuestTime.parse(text)).isEmpty();
    }

    @Test
    void whatIsShownCanBeTypedAgain() {
        assertThat(QuestTime.text(5)).isEqualTo("0:05");
        for (int seconds : new int[]{0, 59, 60, 3599, 3600, 86_400}) {
            assertThat(QuestTime.parse(QuestTime.text(seconds))).hasValue(seconds);
        }
    }
}
