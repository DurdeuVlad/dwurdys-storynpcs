package com.storynpcs.api.event;

import com.storynpcs.domain.common.NamespacedId;

import java.util.UUID;

/**
 * Fired when a boss fight begins, reaches a phase, or ends.
 *
 * @param phase the phase that runs, counted from 1; 0 for a boss without phases
 * @param players how many players have fought so far
 */
public record NpcBossFightEvent(NamespacedId npcId, UUID entityUuid, What what, int phase, int players)
        implements StoryNpcsEvent {

    public enum What {
        STARTED,
        PHASE,
        /** Nobody was left, and the boss started over. */
        RESET,
        DEFEATED
    }
}
