package com.storynpcs.domain.worldevent;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** What the setters of events and dungeons refuse. */
public final class Checks {

    private Checks() {}

    public static String text(String value, int most, String field) {
        if (value != null && value.length() > most) {
            throw new IllegalArgumentException(field + " has at most " + most + " characters");
        }
        return value == null ? "" : value;
    }

    public static int number(int value, int least, int most, String field) {
        if (value < least || value > most) {
            throw new IllegalArgumentException(field + " must be between " + least + " and " + most);
        }
        return value;
    }

    public static <T> List<T> list(List<T> values, int most, String field) {
        if (values == null) return new ArrayList<>();
        if (values.size() > most) throw new IllegalArgumentException(field + " has at most " + most + " entries");
        List<T> kept = new ArrayList<>(values);
        kept.removeIf(Objects::isNull);
        return kept;
    }
}
