package com.storynpcs.domain.worldevent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Events as JSON. */
public final class WorldEventSerde {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private WorldEventSerde() {}

    /** One that no longer changes with the other. */
    public static WorldEvent copy(WorldEvent event) {
        try {
            return MAPPER.readValue(MAPPER.writeValueAsString(event), WorldEvent.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to copy the event " + event.getId(), e);
        }
    }
}
