package com.storynpcs.domain.routine;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalLong;
import java.util.function.Predicate;

/** The day of an NPC: what it does when, and where. Without steps it does all day what its file says. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public class Routine {

    public static final int MAX_STEPS = 24;

    @JsonProperty
    @JsonInclude(JsonInclude.Include.ALWAYS)
    private boolean enabled = true;
    private List<RoutineStep> steps = new ArrayList<>();

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public List<RoutineStep> getSteps() { return steps; }
    public void setSteps(List<RoutineStep> steps) { this.steps = steps == null ? new ArrayList<>() : new ArrayList<>(steps); }

    /** Works from eight, sits down at six in the evening and sleeps from ten, all of it near its own place. */
    public static Routine usualDay() {
        Routine routine = new Routine();
        routine.setSteps(List.of(new RoutineStep("08:00", Activity.WORK), new RoutineStep("18:00", Activity.SIT),
                new RoutineStep("22:00", Activity.SLEEP)));
        return routine;
    }

    @JsonIgnore
    public boolean isUsed() { return enabled && !steps.isEmpty(); }

    /**
     * The step that has begun last. Of those that begin at the same time, one for a weather or for some days
     * counts before one for always, and then the first in the list.
     *
     * @param dayTime the time of the game with all its days
     * @return null when none fits, for example with steps for rain alone
     */
    public RoutineStep stepAt(long dayTime, boolean rain) {
        RoutineStep best = null;
        long bestAge = Long.MAX_VALUE;
        for (RoutineStep step : steps) {
            if (!step.fits(rain)) continue;
            long age = age(step, dayTime);
            if (age < bestAge || age == bestAge && best != null && step.isSpecial() && !best.isSpecial()) {
                best = step;
                bestAge = age;
            }
        }
        return best;
    }

    /** Ticks since the step began last on a day it is for. */
    private static long age(RoutineStep step, long dayTime) {
        long since = Math.floorMod(dayTime - step.tick(), (long) GameClock.DAY);
        long day = Math.floorDiv(dayTime - since, (long) GameClock.DAY);
        for (int back = 0; back < RoutineStep.MAX_DAY; back++) {
            if (step.isOn(day - back)) return since + (long) back * GameClock.DAY;
        }
        return Long.MAX_VALUE;
    }

    /** When a step of that kind begins next, if the weather stays as it is; empty when none does within a week. */
    public OptionalLong next(long dayTime, boolean rain, Predicate<RoutineStep> kind) {
        List<Long> starts = new ArrayList<>();
        for (RoutineStep step : steps) {
            long first = dayTime + GameClock.DAY - Math.floorMod(dayTime - step.tick(), (long) GameClock.DAY);
            for (int day = 0; day <= RoutineStep.MAX_DAY; day++) starts.add(first + (long) day * GameClock.DAY);
        }
        starts.sort(Comparator.naturalOrder());
        for (long start : starts) {
            RoutineStep step = stepAt(start, rain);
            if (step != null && kind.test(step)) return OptionalLong.of(start);
        }
        return OptionalLong.empty();
    }

    /** @throws RuntimeException with what is wrong */
    public void validate() {
        if (steps.size() > MAX_STEPS) throw new IllegalStateException("a day has at most " + MAX_STEPS + " steps");
        for (int i = 0; i < steps.size(); i++) {
            if (steps.get(i) == null) throw new IllegalStateException("step " + (i + 1) + " is empty");
            steps.get(i).validate(i + 1);
        }
    }
}
