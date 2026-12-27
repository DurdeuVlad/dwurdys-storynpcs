package com.storynpcs.domain.dungeon;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Dungeons as JSON. */
public final class DungeonSerde {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private DungeonSerde() {}

    /** One that no longer changes with the other. */
    public static Dungeon copy(Dungeon dungeon) {
        try {
            return MAPPER.readValue(MAPPER.writeValueAsString(dungeon), Dungeon.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to copy the dungeon " + dungeon.getId(), e);
        }
    }
}
