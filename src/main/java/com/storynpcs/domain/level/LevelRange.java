package com.storynpcs.domain.level;

import java.util.random.RandomGenerator;

/** Levels from {@code min} to {@code max}, both included. */
public record LevelRange(int min, int max) {

    /** No server can allow a higher level, see {@code levels.maxLevel}. */
    public static final int HIGHEST = 1000;

    public LevelRange {
        if (min < 1 || max > HIGHEST) {
            throw new IllegalArgumentException("levels must be between 1 and " + HIGHEST);
        }
        if (min > max) throw new IllegalArgumentException("the lowest level must not be above the highest one");
    }

    public boolean contains(int level) { return level >= min && level <= max; }

    public int clamp(int level) { return Math.max(min, Math.min(max, level)); }

    public int pick(RandomGenerator random) { return min + random.nextInt(max - min + 1); }

    /** As much of it as {@code highest} allows; at least one level is left. */
    public LevelRange upTo(int highest) {
        int top = Math.max(1, highest);
        return max <= top ? this : new LevelRange(Math.min(min, top), top);
    }

    @Override
    public String toString() { return min == max ? String.valueOf(min) : min + "-" + max; }
}
