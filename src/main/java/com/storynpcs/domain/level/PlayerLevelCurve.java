package com.storynpcs.domain.level;

/** The experience a level takes: the game's own curve, stretched or shortened by a server. */
public final class PlayerLevelCurve {

    private PlayerLevelCurve() {}

    /** All experience from nothing to the start of a level, as the game counts it. */
    public static long experienceAt(int level) {
        long n = Math.max(0, level);
        if (n <= 16) return n * n + 6 * n;
        // The game's formulas have halves in them, which always cancel out.
        return n <= 31 ? (5 * n * n - 81 * n + 720) / 2 : (9 * n * n - 325 * n + 4440) / 2;
    }

    /**
     * The level that an amount of experience reaches.
     * @param percent how much experience a level takes, in percent of the game's own amount
     */
    public static int levelAt(long experience, int percent, int highest) {
        int low = 0;
        int high = highest;
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            if (needed(middle, percent) <= experience) low = middle; else high = middle - 1;
        }
        return low;
    }

    public static long needed(int level, int percent) {
        return -Math.floorDiv(-experienceAt(level) * percent, 100);
    }
}
