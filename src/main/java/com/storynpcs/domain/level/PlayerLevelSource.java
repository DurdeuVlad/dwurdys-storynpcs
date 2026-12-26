package com.storynpcs.domain.level;

/** What the level of a player is; StoryNPCs has no classes and skills of its own. */
public enum PlayerLevelSource {
    /** All experience ever earned, on the game's own curve. */
    EARNED_XP,
    /** The green number above the hotbar. */
    XP_LEVEL,
    /** The level of the player in Lifepath; without that mod it is as with {@link #EARNED_XP}. */
    LIFEPATH,
    /** A score that commands, data packs or other mods set. */
    SCOREBOARD
}
