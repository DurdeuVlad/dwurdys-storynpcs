package com.storynpcs.domain.level;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * The {@code level} block of an NPC file. An NPC without it has no level and exactly the health,
 * damage and drops that its file says.
 */
public class NpcLevel {

    /** For {@link #getStatsFor}: the numbers in the file count as they are, whatever the level. */
    public static final int STATS_AS_WRITTEN = 0;
    public static final int MAX_ABOVE = 100;

    @JsonProperty
    private LevelSource from = LevelSource.RANGE;

    @JsonProperty
    private int min = 1;

    @JsonProperty
    private int max = 1;

    @JsonProperty
    private NpcRank rank = NpcRank.NORMAL;

    /** The level for which the health and damage in the file are meant. */
    @JsonProperty
    private int statsFor = 1;

    /** With {@link LevelSource#PLAYERS}: how far above the players, or below them when negative. */
    @JsonProperty
    private int abovePlayers;

    public NpcLevel() {}

    public NpcLevel(int min, int max) {
        setMin(min);
        setMax(max);
    }

    public LevelSource getFrom() { return from; }
    public void setFrom(LevelSource from) { this.from = from == null ? LevelSource.RANGE : from; }

    public int getMin() { return min; }
    public void setMin(int min) { this.min = checked(min); }

    public int getMax() { return max; }
    public void setMax(int max) { this.max = checked(max); }

    private static int checked(int level) {
        if (level < 1 || level > LevelRange.HIGHEST) {
            throw new IllegalArgumentException("level must be between 1 and " + LevelRange.HIGHEST);
        }
        return level;
    }

    /** The levels it can have. A file with only {@code min} means that one level, since the highest is never below the lowest. */
    @JsonIgnore
    public LevelRange getRange() { return new LevelRange(min, Math.max(min, max)); }

    public NpcRank getRank() { return rank; }
    public void setRank(NpcRank rank) { this.rank = rank == null ? NpcRank.NORMAL : rank; }

    public int getStatsFor() { return statsFor; }
    public void setStatsFor(int statsFor) {
        this.statsFor = statsFor == STATS_AS_WRITTEN ? statsFor : checked(statsFor);
    }

    @JsonIgnore
    public boolean isGrowing() { return statsFor != STATS_AS_WRITTEN; }

    public int getAbovePlayers() { return abovePlayers; }
    public void setAbovePlayers(int abovePlayers) {
        if (Math.abs(abovePlayers) > MAX_ABOVE) {
            throw new IllegalArgumentException("abovePlayers must be between -" + MAX_ABOVE + " and " + MAX_ABOVE);
        }
        this.abovePlayers = abovePlayers;
    }
}
