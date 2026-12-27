package com.storynpcs.domain.check;

/** What players see on an answer with a skill check before they choose it. */
public enum CheckShow {
    /** How likely it works, and what helps them. */
    CHANCE,
    /** The number they need, and what helps them. */
    DIFFICULTY,
    /** Only what skill it takes. */
    NOTHING
}
