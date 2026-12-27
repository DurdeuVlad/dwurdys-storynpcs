package com.storynpcs.domain.ranking;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;

/** Since when it counts. A new week gives everybody the same chance again. */
public enum RankingPeriod {
    ALL_TIME, MONTH, WEEK, DAY;

    /** A number for the day, week or month that this date is in; another one means that a new one has begun. */
    public long numberOf(LocalDate date, DayOfWeek weekStart) {
        return switch (this) {
            case ALL_TIME -> 0;
            case MONTH -> date.getYear() * 12L + date.getMonthValue() - 1;
            case WEEK -> date.with(TemporalAdjusters.previousOrSame(weekStart)).toEpochDay();
            case DAY -> date.toEpochDay();
        };
    }
}
