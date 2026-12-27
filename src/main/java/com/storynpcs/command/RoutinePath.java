package com.storynpcs.command;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.storynpcs.domain.ai.Waypoint;
import com.storynpcs.domain.routine.Activity;
import com.storynpcs.domain.routine.Routine;
import com.storynpcs.domain.routine.RoutinePlace;
import com.storynpcs.domain.routine.RoutineStep;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Changes one value of a daily routine by its path, such as {@code steps.2.place}. */
final class RoutinePath {

    /** Stands for the place and the direction of whoever types the command. */
    static final String HERE = "here";
    private static final String NUMBER = "-?[0-9]{1,8}(\\.[0-9]{1,6})?";

    private static final ValuePath<Routine> VALUES = new ValuePath<>(Routine.class, "a daily routine", RoutinePath::read);

    private RoutinePath() {}

    /** @throws RuntimeException with what is wrong, in words for the author */
    static Routine set(@Nullable Routine day, String path, String value) { return checked(VALUES.set(orNew(day), path, value)); }

    /** New parts of the day go where they belong by the clock. */
    static Routine add(@Nullable Routine day, String path, String value) {
        Routine changed = checked(VALUES.add(orNew(day), path, value));
        if (path.equals("steps")) {
            List<RoutineStep> steps = new ArrayList<>(changed.getSteps());
            steps.sort(Comparator.comparingInt(RoutineStep::tick));
            changed.setSteps(steps);
        }
        return changed;
    }

    static Routine remove(@Nullable Routine day, String path) { return checked(VALUES.remove(orNew(day), path)); }

    static List<String> suggest(@Nullable Routine day, String typed) { return VALUES.suggest(day, typed); }

    static List<String> suggestValues(String path, boolean adding) {
        Class<?> type = VALUES.typeOf(path, adding);
        if (type == RoutineStep.class) {
            return Arrays.stream(Activity.values()).map(one -> switch (one) {
                case WORK -> "08:00 work";
                case STAND -> "12:00 stand here";
                case WANDER -> "15:00 wander here";
                case PATROL -> "17:00 patrol";
                case SIT -> "18:00 sit here";
                case SLEEP -> "22:00 sleep";
            }).toList();
        }
        if (type == RoutinePlace.class) return List.of(HERE, ValuePath.NOTHING);
        if (type == Waypoint.class) return List.of(HERE);
        if (path.endsWith(".at")) return List.of("08:00", "12:00", "18:00", "22:00");
        return adding ? List.of() : VALUES.suggestValues(path);
    }

    /** Puts a place in for the word "here"; the direction comes behind an @, because only some places have one. */
    static String withPlace(String value, double x, double y, double z, float yaw) {
        String here = String.format(Locale.ROOT, "%.1f %.1f %.1f @%d", x, y, z, Math.round(yaw));
        return value.trim().equals(HERE) || value.trim().endsWith(" " + HERE)
                ? value.trim().substring(0, value.trim().length() - HERE.length()) + here : value;
    }

    private static @Nullable JsonNode read(Class<?> type, String text) {
        if (text.isBlank() || text.startsWith("{") || text.startsWith("[")) return null;
        String[] words = text.split("\\s+");
        if (type == RoutineStep.class) {
            if (words.length < 2) throw new IllegalArgumentException("name a time and what it does, such as '18:00 sit here'");
            ObjectNode step = ValuePath.object().put("at", words[0]).put("do", PathWords.word(Activity.class, words[1]).name());
            if (words.length > 2) step.set("place", point(Arrays.copyOfRange(words, 2, words.length), "yaw"));
            return step;
        }
        if (type == RoutinePlace.class) return point(words, "yaw");
        return type == Waypoint.class ? point(words, "waitTicks") : null;
    }

    private static ObjectNode point(String[] words, String fourth) {
        boolean looks = words.length == 4 && words[3].startsWith("@");
        String last = words.length < 4 ? null : looks ? words[3].substring(1) : words[3];
        if (words.length < 3 || words.length > 4 || !Arrays.stream(words).limit(3).allMatch(word -> word.matches(NUMBER))
                || last != null && !last.matches(NUMBER)) {
            throw new IllegalArgumentException("a place is 'here' or three numbers, such as '100 64 -20'");
        }
        ObjectNode point = ValuePath.object().put("x", Double.parseDouble(words[0])).put("y", Double.parseDouble(words[1]))
                .put("z", Double.parseDouble(words[2]));
        if (last == null || looks && !fourth.equals("yaw")) return point;
        return fourth.equals("yaw") ? point.put(fourth, Double.parseDouble(last)) : point.put(fourth, (int) Double.parseDouble(last));
    }

    private static Routine orNew(@Nullable Routine day) { return day == null ? new Routine() : day; }

    private static Routine checked(Routine day) {
        day.validate();
        return day;
    }
}
