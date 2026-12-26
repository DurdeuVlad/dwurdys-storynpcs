package com.storynpcs.domain.level;

/** Where an NPC gets its level from. */
public enum LevelSource {
    /** Any level from the lowest to the highest of its definition. */
    RANGE,
    /** The levels of the region that its home is in. Outside of all regions it is as with {@link #RANGE}. */
    REGION,
    /** The level of the players near it, between the lowest and the highest of its definition. */
    PLAYERS,
    /** The level of the NPC that called it. Without one it is as with {@link #RANGE}. */
    CALLER
}
