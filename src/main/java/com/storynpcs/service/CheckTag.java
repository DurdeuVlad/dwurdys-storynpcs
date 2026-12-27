package com.storynpcs.service;

import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * What a player sees of the skill check of an answer. What the server keeps to itself is {@link #HIDDEN}.
 *
 * @param dice        such as {@code 1d20}, or {@code none}
 * @param chance      in percent
 * @param parts       what the bonus is made of
 * @param waitSeconds for {@link State#WAITING}: how long until the player can try again
 */
public record CheckTag(Component name, int color, Component about, State state, String dice, int difficulty, int bonus,
                       int chance, List<Part> parts, int waitSeconds) {

    public static final int HIDDEN = -1;

    public enum State {
        /** Choosing the answer rolls. */
        OPEN,
        /** The player has succeeded before: it works without a roll. */
        PASSED,
        /** The player failed and can try again later. */
        WAITING,
        /** The player failed and needs a higher bonus. */
        NEEDS_BETTER,
        /** The player failed for good. */
        LOST;

        public boolean isLocked() { return this == WAITING || this == NEEDS_BETTER || this == LOST; }
    }

    /** One thing that helps or hinders, such as "Scholarship +3". */
    public record Part(Component name, int amount) {}

    public CheckTag {
        parts = List.copyOf(parts);
    }

    public boolean showsDifficulty() { return difficulty != HIDDEN; }

    public boolean showsChance() { return chance != HIDDEN; }
}
