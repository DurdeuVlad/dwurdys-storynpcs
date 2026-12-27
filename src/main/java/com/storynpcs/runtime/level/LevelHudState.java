package com.storynpcs.runtime.level;

/** Client: the level of this player, to compare NPCs with. */
public final class LevelHudState {

    private volatile int level;

    /** 0 in a world without levels. */
    public int level() { return level; }

    public void set(int level) { this.level = Math.max(0, level); }
}
