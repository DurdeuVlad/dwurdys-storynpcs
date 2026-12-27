package com.storynpcs.command;

import com.storynpcs.domain.routine.Activity;
import com.storynpcs.domain.routine.Routine;
import com.storynpcs.domain.routine.RoutinePlace;
import com.storynpcs.domain.routine.RoutineStep;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RoutinePathTest {

    private static String here(String value) { return RoutinePath.withPlace(value, -10.5, 64, 20.5, 89.6F); }

    @Test
    @DisplayName("A whole day can be made with commands")
    void everything() {
        Routine day = RoutinePath.add(null, "steps", here("18:00 sit here"));
        day = RoutinePath.add(day, "steps", "8:00 work");
        assertThat(day.getSteps()).as("by the clock").extracting(RoutineStep::getActivity)
                .containsExactly(Activity.WORK, Activity.SIT);
        assertThat(day.getSteps().get(1).getPlace()).isEqualTo(new RoutinePlace(-10.5, 64, 20.5, 90F));
        day = RoutinePath.set(day, "steps.2.place", "100 64 -20");
        assertThat(day.getSteps().get(1).getPlace()).isEqualTo(new RoutinePlace(100, 64, -20, null));
        day = RoutinePath.set(day, "steps.2.place", "none");
        assertThat(day.getSteps().get(1).getPlace()).isNull();
        day = RoutinePath.set(day, "steps.2.do", "patrol");
        day = RoutinePath.set(day, "steps.2.path.mode", "loop");
        day = RoutinePath.add(day, "steps.2.path.waypoints", here("here"));
        day = RoutinePath.add(day, "steps.2.path.waypoints", "1 64 1 40");
        assertThat(day.getSteps().get(1).getPath().size()).isEqualTo(2);
        assertThat(day.getSteps().get(1).getPath().getWaypoints().get(1).waitTicks()).isEqualTo(40);
        day = RoutinePath.set(day, "steps.2.weather", "rain");
        day = RoutinePath.add(day, "steps.2.days", "6");
        day = RoutinePath.set(day, "steps.2.services", "true");
        day = RoutinePath.set(day, "steps.2.refusal", "Not now, @player.");
        day = RoutinePath.add(day, "steps.2.lines", "What a night.");
        assertThat(day.getSteps().get(1).getLines()).containsExactly("What a night.");
        assertThat(RoutinePath.remove(day, "steps.1").getSteps()).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"steps | 18:00 | name a time", "steps | 18:00 dance | dance", "steps | 25:00 work | needs a time",
            "steps | 18:00 sit there | a place is"})
    @DisplayName("What cannot be is refused in words")
    void refuses(String path, String value, String says) {
        assertThatThrownBy(() -> RoutinePath.add(Routine.usualDay(), path, value)).hasMessageContaining(says);
    }

    @Test
    @DisplayName("A line may say 'here' in the middle")
    void lines() {
        assertThat(here("I live here, you know")).isEqualTo("I live here, you know");
    }
}
