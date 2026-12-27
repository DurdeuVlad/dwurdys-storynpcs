package com.storynpcs.domain.quest;

import java.util.Locale;
import java.util.OptionalInt;

/** Times as people write them: "4:05", "1:00:00" with hours, or just a number of seconds. */
public final class QuestTime {

    private QuestTime() {}

    public static String text(int seconds) {
        return seconds >= 3600
                ? String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    /** In seconds; empty when the text is no time or longer than a quest may take. */
    public static OptionalInt parse(String text) {
        String[] parts = text.trim().split(":", -1);
        if (parts.length > 3) return OptionalInt.empty();
        long seconds = 0;
        for (int i = 0; i < parts.length; i++) {
            if (!parts[i].matches("\\d{1,6}")) return OptionalInt.empty();
            int part = Integer.parseInt(parts[i]);
            if (i > 0 && part > 59) return OptionalInt.empty();
            seconds = seconds * 60 + part;
        }
        return seconds <= Quest.MAX_TIME_LIMIT_SECONDS ? OptionalInt.of((int) seconds) : OptionalInt.empty();
    }
}
