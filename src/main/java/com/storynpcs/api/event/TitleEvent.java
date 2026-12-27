package com.storynpcs.api.event;

import com.storynpcs.domain.common.NamespacedId;

import java.util.UUID;

/** A player earned or lost a title, put one on, or took it off. */
public record TitleEvent(UUID playerUuid, NamespacedId titleId, Kind kind) implements StoryNpcsEvent {
    public enum Kind { EARNED, LOST, PUT_ON, TAKEN_OFF }
}
