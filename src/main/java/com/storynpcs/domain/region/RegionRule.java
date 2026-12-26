package com.storynpcs.domain.region;

import com.fasterxml.jackson.annotation.JsonCreator;

import java.util.Locale;

/** What a region can allow or forbid. A rule that it does not mention is as everywhere else. */
public enum RegionRule {
    /** Placing and breaking blocks, buckets, item frames, paintings and armor stands. */
    BUILD,
    /** Chests, barrels, furnaces and everything else that holds items. */
    CONTAINERS,
    /** Doors, gates, buttons, levers and other blocks that players use. */
    USE,
    /** Players and their companions hurting players. */
    PVP,
    /** Explosions breaking blocks. */
    EXPLOSIONS,
    /** Mobs changing blocks, such as endermen. */
    MOB_GRIEFING,
    /** Monsters appearing by themselves. NPCs are no monsters. */
    MONSTERS;

    /** The part of a text key that names it. */
    public String key() { return name().toLowerCase(Locale.ROOT); }

    /** Files may say it in small letters. */
    @JsonCreator
    public static RegionRule of(String name) { return valueOf(name.trim().toUpperCase(Locale.ROOT)); }

    public enum Decision {
        ALLOW, DENY;

        @JsonCreator
        public static Decision of(String name) { return valueOf(name.trim().toUpperCase(Locale.ROOT)); }
    }
}
