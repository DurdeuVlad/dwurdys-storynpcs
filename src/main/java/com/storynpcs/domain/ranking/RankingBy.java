package com.storynpcs.domain.ranking;

/** What players are ranked by. */
public enum RankingBy {
    /** Different quests completed. */
    QUESTS(Target.NONE),
    /** Victories over an NPC, or over all of them. */
    NPC_DEFEATS(Target.NPC),
    /** Different drops found of a boss, or of all of them. */
    BOSS_DROPS(Target.NPC),
    TITLES(Target.NONE),
    /** Dungeons finished, each time counted. */
    DUNGEONS(Target.NONE),
    /** Different regions entered. */
    REGIONS(Target.NONE),
    LEVEL(Target.NONE),
    /** Coins in the wallet. */
    COINS(Target.NONE),
    /** Reputation with a faction. */
    FACTION(Target.FACTION),
    /** Any scoreboard objective, so everything that the game, commands and other mods count. */
    SCORE(Target.OBJECTIVE);

    /** What has to be named for it. */
    public enum Target { NONE, NPC, FACTION, OBJECTIVE }

    private final Target target;

    RankingBy(Target target) { this.target = target; }

    public Target target() { return target; }

    /** An NPC may be left out, which means all of them. */
    public boolean needsTarget() { return target == Target.FACTION || target == Target.OBJECTIVE; }
}
