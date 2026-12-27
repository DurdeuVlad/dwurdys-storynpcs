package com.storynpcs.api.event;

import com.storynpcs.domain.common.NamespacedId;

/**
 * Something happened in a world event, such as a raid.
 *
 * @param stage   the stage that runs, counted from 1
 * @param players how many players have helped so far
 */
public record WorldEventEvent(NamespacedId eventId, What what, int stage, int players) implements StoryNpcsEvent {

    public enum What {
        STARTED,
        /** A stage began. */
        STAGE,
        WON,
        LOST,
        /** It ended without a result, by a command or because nobody came. */
        CANCELLED,
        /** The enemies who held the place after a lost event are gone. */
        FREED
    }
}
