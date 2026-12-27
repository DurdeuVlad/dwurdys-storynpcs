package com.storynpcs.domain.level;

/**
 * How health, damage and experience of NPCs grow with their level: by the same amount each level,
 * times the factor of their rank. One table for all NPCs of a server.
 */
public record LevelGrowth(Curve health, Curve damage, Curve experience) {

    /** @param perLevelPercent how much each level adds, in percent of what the NPC has at level 1 */
    public record Curve(int perLevelPercent, int elitePercent, int bossPercent) {

        /** What to multiply a number with that was written for level {@code writtenFor}. */
        public double factor(int level, NpcRank rank, int writtenFor) {
            if (level < 1 || writtenFor == NpcLevel.STATS_AS_WRITTEN) return 1;
            return atLevel(level) / atLevel(writtenFor) * switch (rank) {
                case NORMAL -> 1;
                case ELITE -> elitePercent / 100.0;
                case BOSS -> bossPercent / 100.0;
            };
        }

        private double atLevel(int level) { return 1 + perLevelPercent / 100.0 * (level - 1); }
    }

    /**
     * The share of its experience that an NPC far below a player still gives.
     * @param fullUntil so many levels below the player it still gives all of it; 0 is always
     */
    public static double shareForPlayer(int npcLevel, int playerLevel, int fullUntil) {
        if (fullUntil <= 0 || npcLevel < 1 || playerLevel < 1) return 1;
        int tooFar = playerLevel - npcLevel - fullUntil;
        return tooFar <= 0 ? 1 : Math.max(0, 1 - tooFar * LOST_PER_LEVEL);
    }

    private static final double LOST_PER_LEVEL = 0.2;
}
