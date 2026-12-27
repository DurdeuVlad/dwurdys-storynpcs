package com.storynpcs.domain.board;

import com.storynpcs.domain.quest.RepeatSchedule;

import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;

/** When a board brings new tasks. */
public enum BoardReset {
    DAILY,
    WEEKLY,
    /** Every so many hours, counted from the start of each day. */
    HOURS;

    /** From when until when the same tasks are there. */
    public record Period(Instant start, Instant end) {}

    /** The period that {@code now} is in. */
    public Period periodAt(Instant now, RepeatSchedule clock, int hours) {
        ZonedDateTime day = clock.boundaryFor(now);
        ZonedDateTime nextDay = clock.boundaryFor(day.plusHours(36).toInstant());
        return switch (this) {
            case DAILY -> new Period(day.toInstant(), nextDay.toInstant());
            case WEEKLY -> {
                ZonedDateTime week = clock.weekBoundaryFor(now);
                yield new Period(week.toInstant(), week.plusWeeks(1).toInstant());
            }
            case HOURS -> {
                Duration length = Duration.ofHours(Math.max(1, hours));
                Instant start = day.toInstant().plus(length.multipliedBy(
                        Duration.between(day.toInstant(), now).dividedBy(length)));
                Instant end = start.plus(length);
                yield new Period(start, end.isAfter(nextDay.toInstant()) ? nextDay.toInstant() : end);
            }
        };
    }
}
