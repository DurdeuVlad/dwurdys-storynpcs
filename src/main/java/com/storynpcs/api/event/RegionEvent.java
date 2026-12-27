package com.storynpcs.api.event;

import com.storynpcs.domain.common.NamespacedId;

import java.util.UUID;

/** A player came into a region, went out of it, or was there for the first time. */
public record RegionEvent(UUID playerUuid, NamespacedId regionId, Kind kind) implements StoryNpcsEvent {
    public enum Kind { ENTERED, LEFT, FOUND }
}
