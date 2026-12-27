package com.storynpcs.domain.level;

/** How an NPC compares to a player. The steps and colors are those that players know from other RPGs. */
public enum LevelGap {
    /** Too strong for one player. */
    FAR_ABOVE(0xFF5555),
    ABOVE(0xFFAA00),
    EVEN(0xFFFF55),
    BELOW(0x55FF55),
    FAR_BELOW(0xAAAAAA);

    private final int color;

    LevelGap(int color) { this.color = color; }

    public int color() { return color; }

    public static LevelGap of(int npcLevel, int playerLevel) {
        int above = npcLevel - playerLevel;
        if (above >= 5) return FAR_ABOVE;
        if (above >= 3) return ABOVE;
        if (above >= -2) return EVEN;
        return above >= -7 ? BELOW : FAR_BELOW;
    }
}
