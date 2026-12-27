package com.storynpcs.domain.worldevent;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/** One of the reasons why an event begins by itself. */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class EventStart {

    public enum When {
        /** At a time of the day in the game, such as 18:00 for dusk. */
        GAME_TIME,
        /** At a time of the real day, such as 20:00 on Saturdays. */
        REAL_TIME,
        /** Again and again after so many minutes in which somebody was online. */
        EVERY,
        /** When players come near the place. */
        NEAR
    }

    public static final int MAX_MINUTES = 60 * 24 * 30;
    public static final int GAME_DAY = 24_000;
    /** The day of the game begins at six in the morning. */
    private static final int DAWN = 6 * 60;
    private static final int MINUTES = 24 * 60;

    @JsonProperty
    @JsonInclude(JsonInclude.Include.ALWAYS)
    private When when = When.EVERY;

    /** GAME_TIME and REAL_TIME: hours and minutes, such as "18:30". */
    @JsonProperty
    private String at = "";

    /** REAL_TIME: only on these days; empty for every day. */
    @JsonProperty
    private List<DayOfWeek> days = new ArrayList<>();

    @JsonProperty
    private int minutes = 60;

    /** NEAR: how close to the middle; 0 for whoever takes part, see {@link EventPlace#getRadius}. */
    @JsonProperty
    private int blocks;

    /** NEAR: how many players have to be there. */
    @JsonProperty
    private int players = 1;

    /** How often it really begins when its time has come. */
    @JsonProperty
    private int chancePercent = 100;

    public When getWhen() { return when; }
    public void setWhen(When when) { this.when = when == null ? When.EVERY : when; }

    public String getAt() { return at; }
    public void setAt(String at) { this.at = Checks.text(at, 8, "at").trim(); }

    public List<DayOfWeek> getDays() { return days; }
    public void setDays(List<DayOfWeek> days) {
        this.days = new ArrayList<>(Checks.list(days, 7, "days").stream().distinct().sorted().toList());
    }

    public int getMinutes() { return minutes; }
    public void setMinutes(int minutes) { this.minutes = Checks.number(minutes, 1, MAX_MINUTES, "minutes"); }

    public int getBlocks() { return blocks; }
    public void setBlocks(int blocks) { this.blocks = Checks.number(blocks, 0, EventPlace.MAX_RADIUS, "blocks"); }

    public int getPlayers() { return players; }
    public void setPlayers(int players) { this.players = Checks.number(players, 1, 100, "players"); }

    public int getChancePercent() { return chancePercent; }
    public void setChancePercent(int percent) { this.chancePercent = Checks.number(percent, 1, 100, "chancePercent"); }

    // ---- what it means ----

    /** Empty when {@link #getAt} is not a time. */
    @JsonIgnore
    public Optional<LocalTime> getTime() {
        try {
            return Optional.of(LocalTime.parse(at.length() == 4 ? "0" + at : at));
        } catch (DateTimeParseException notATime) {
            return Optional.empty();
        }
    }

    /** GAME_TIME: the tick of the day in the game. */
    @JsonIgnore
    public int getGameTick() {
        LocalTime time = getTime().orElse(LocalTime.of(6, 0));
        return Math.floorMod(time.getHour() * 60 + time.getMinute() - DAWN, MINUTES) * GAME_DAY / MINUTES;
    }

    /** GAME_TIME: whether its moment lies between two times of the game, the second included. */
    public boolean isBetween(long before, long now) {
        long tick = getGameTick();
        return Math.floorDiv(before - tick, (long) GAME_DAY) < Math.floorDiv(now - tick, (long) GAME_DAY);
    }

    /** GAME_TIME: ticks until it comes again. */
    public long ticksUntil(long now) { return GAME_DAY - Math.floorMod(now - getGameTick(), GAME_DAY); }

    /**
     * REAL_TIME: the first time after a moment.
     *
     * @param isOpen the days on which the event happens at all
     * @return empty when there is none within a year
     */
    public Optional<ZonedDateTime> next(ZonedDateTime after, Predicate<LocalDate> isOpen) {
        LocalTime time = getTime().orElse(null);
        if (time == null) return Optional.empty();
        for (int ahead = 0; ahead <= 366; ahead++) {
            LocalDate day = after.toLocalDate().plusDays(ahead);
            if (!days.isEmpty() && !days.contains(day.getDayOfWeek()) || !isOpen.test(day)) continue;
            ZonedDateTime then = day.atTime(time).atZone(after.getZone());
            if (then.isAfter(after)) return Optional.of(then);
        }
        return Optional.empty();
    }

    /** What is wrong with it, or null. */
    public String problem(EventPlace place) {
        return switch (when) {
            case GAME_TIME, REAL_TIME -> getTime().isPresent() ? null
                    : "needs a time in 'at', such as \"18:30\", and has \"" + at + "\"";
            case NEAR -> place.isNearPlayer() ? "cannot wait for players near a place that is chosen near a player" : null;
            case EVERY -> null;
        };
    }
}
