package com.storynpcs.domain.routine;

import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Optional;

/** The clock of the game: a day has 24,000 ticks and begins at six in the morning. */
public final class GameClock {

    public static final int DAY = 24_000;
    private static final int DAWN = 6 * 60;
    private static final int MINUTES = 24 * 60;

    private GameClock() {}

    /** A time such as "8:00" or "18:30"; empty when it is none. */
    public static Optional<LocalTime> parse(String text) {
        if (text == null) return Optional.empty();
        String time = text.trim();
        try {
            return Optional.of(LocalTime.parse(time.length() == 4 ? "0" + time : time));
        } catch (DateTimeParseException notATime) {
            return Optional.empty();
        }
    }

    /** The tick of the day at which it is this late. */
    public static int tick(LocalTime time) {
        return Math.floorMod(time.getHour() * 60 + time.getMinute() - DAWN, MINUTES) * DAY / MINUTES;
    }

    /** Ticks for so many minutes of the game. */
    public static int ticks(int minutes) { return minutes * DAY / MINUTES; }

    /** What the clock shows, such as "08:00". */
    public static String show(long dayTime) {
        int minute = (int) (Math.floorMod(dayTime, (long) DAY) * MINUTES / DAY + DAWN) % MINUTES;
        return String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60);
    }

    /** A span such as "18:00..22:00"; the end does not belong to it, and it may go past midnight. */
    public record Span(int from, int to) {

        public static Optional<Span> parse(String text) {
            String[] ends = text == null ? new String[0] : text.split("\\.\\.", -1);
            if (ends.length != 2) return Optional.empty();
            var from = GameClock.parse(ends[0]);
            var to = GameClock.parse(ends[1]);
            return from.isEmpty() || to.isEmpty() || from.equals(to) ? Optional.empty()
                    : Optional.of(new Span(tick(from.get()), tick(to.get())));
        }

        public boolean contains(long dayTime) {
            return Math.floorMod(dayTime - from, (long) DAY) < Math.floorMod(to - from, DAY);
        }
    }
}
