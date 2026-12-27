package com.storynpcs.domain.routine;

/** What an NPC does during a part of its day. */
public enum Activity {
    /** What it does without a routine: its job, and it stands, wanders or walks its path as its file says. */
    WORK,
    STAND,
    /** Strolls around the place. */
    WANDER,
    /** Walks from point to point. */
    PATROL,
    /** On a free seat near the place, or on the ground there. */
    SIT,
    /** In a free bed near the place, or on the ground there. */
    SLEEP;

    /** Looks for a seat or a bed near its place. */
    public boolean rests() { return this == SIT || this == SLEEP; }

    /** Stays on one spot. */
    public boolean staysPut() { return this == STAND || rests(); }
}
