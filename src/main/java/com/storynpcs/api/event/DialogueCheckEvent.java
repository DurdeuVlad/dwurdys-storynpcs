package com.storynpcs.api.event;

import com.storynpcs.domain.common.NamespacedId;

import java.util.List;
import java.util.UUID;

/**
 * A player rolled a skill check.
 *
 * @param dialogueId the conversation, or null when a command asked for the check
 * @param nodeId     the line whose answer it was; empty for a command
 * @param faces      what each die showed; empty for a check without dice
 * @param total      the dice and the bonus together
 */
public record DialogueCheckEvent(UUID playerUuid, NamespacedId dialogueId, String nodeId, NamespacedId checkId,
                                 List<Integer> faces, int bonus, int total, int difficulty,
                                 boolean passed) implements StoryNpcsEvent {}
