package com.storynpcs.domain.worldevent;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDate;
import java.time.MonthDay;
import java.time.format.DateTimeParseException;
import java.util.Optional;

/**
 * Some days of the real year, such as a holiday. Without a year, "12-20" to "01-06", they come back every year.
 *
 * @param from the first day, as "MM-DD" or "YYYY-MM-DD"
 * @param to   the last day, written like the first
 * @param name what players read in the calendar, such as Winter Feast; may be empty
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record CalendarDays(String from, String to, String name) {

    @JsonCreator
    public CalendarDays(@JsonProperty(value = "from", required = true) String from,
                        @JsonProperty("to") String to, @JsonProperty("name") String name) {
        this.from = from == null ? "" : from.trim();
        this.to = to == null || to.isBlank() ? this.from : to.trim();
        this.name = Checks.text(name, WorldEvent.MAX_NAME, "name");
        String problem = problem(this.from, this.to);
        if (problem != null) throw new IllegalArgumentException(problem);
    }

    /** "12-20..01-06", or one day alone. */
    public static Optional<CalendarDays> parse(String text) {
        if (text == null) return Optional.empty();
        String[] ends = text.trim().split("\\s*\\.\\.\\s*", 2);
        try {
            return Optional.of(new CalendarDays(ends[0], ends.length < 2 ? "" : ends[1], ""));
        } catch (IllegalArgumentException notDays) {
            return Optional.empty();
        }
    }

    /** What {@link #parse} reads. */
    public String asText() { return from.equals(to) ? from : from + ".." + to; }

    public boolean contains(LocalDate day) {
        if (isOfOneYear(from)) {
            return !day.isBefore(LocalDate.parse(from)) && !day.isAfter(LocalDate.parse(to));
        }
        MonthDay first = MonthDay.parse("--" + from), last = MonthDay.parse("--" + to), that = MonthDay.from(day);
        return first.isAfter(last) ? !that.isBefore(first) || !that.isAfter(last)
                : !that.isBefore(first) && !that.isAfter(last);
    }

    private static boolean isOfOneYear(String day) { return day.length() > 5; }

    private static String problem(String from, String to) {
        try {
            if (isOfOneYear(from) != isOfOneYear(to)) return "both days need a year, or neither: " + from + " and " + to;
            if (!isOfOneYear(from)) {
                MonthDay.parse("--" + from);
                MonthDay.parse("--" + to);
            } else if (LocalDate.parse(to).isBefore(LocalDate.parse(from))) {
                return to + " comes before " + from;
            }
            return null;
        } catch (DateTimeParseException notADay) {
            return "days are written as \"12-24\" or \"2026-12-24\", not \"" + from + "\" and \"" + to + "\"";
        }
    }
}
