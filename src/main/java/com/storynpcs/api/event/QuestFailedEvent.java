package com.storynpcs.api.event;

import com.storynpcs.domain.common.NamespacedId;

import java.util.UUID;

/** A running quest ended without success, such as when its time was up. The player can start it again. */
public record QuestFailedEvent(UUID playerUuid, NamespacedId questId) implements StoryNpcsEvent {}
