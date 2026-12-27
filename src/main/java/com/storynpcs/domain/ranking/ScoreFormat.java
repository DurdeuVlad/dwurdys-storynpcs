package com.storynpcs.domain.ranking;

import java.util.Locale;

/** How a value is written on a board. */
public enum ScoreFormat {
    NUMBER,
    /** Game ticks as a time, such as for the time somebody played. */
    TICKS,
    /** Seconds as a time, such as for a race. */
    SECONDS;

    private static final long MILLION = 1_000_000;

    public String write(long value) {
        return switch (this) {
            case NUMBER -> number(value);
            case TICKS -> time(value / 20);
            case SECONDS -> time(value);
        };
    }

    private static String number(long value) {
        if (Math.abs(value) >= 10 * MILLION) {
            boolean billions = Math.abs(value) >= 10_000 * MILLION;
            return String.format(Locale.ROOT, "%,d%s", value / (billions ? 1000 * MILLION : MILLION), billions ? "B" : "M");
        }
        return String.format(Locale.ROOT, "%,d", value);
    }

    private static String time(long seconds) {
        long hours = seconds / 3600;
        if (hours > 0) return String.format(Locale.ROOT, "%,dh %02dm", hours, seconds / 60 % 60);
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }
}
