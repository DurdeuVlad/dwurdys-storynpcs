package com.storynpcs.domain.boss;

/** Whom or what an attack is aimed at. */
public enum BossAim {
    /** The boss itself: a circle around its feet. */
    SELF,
    /** Whoever the boss is fighting. */
    TARGET,
    /** Any one of the fighters, so that nobody is safe at the back. */
    RANDOM,
    /** The fighter who is farthest away. */
    FARTHEST
}
