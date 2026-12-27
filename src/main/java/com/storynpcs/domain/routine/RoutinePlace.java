package com.storynpcs.domain.routine;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Where a part of the day happens, in the world the NPC lives in.
 *
 * @param yaw which way it looks; null leaves that to the seat or the bed
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RoutinePlace(@JsonProperty("x") double x, @JsonProperty("y") double y, @JsonProperty("z") double z,
                           @JsonProperty("yaw") Float yaw) {

    /** Farther from its home than this, an NPC does not go: then the place belongs to another copy of the map. */
    public static final double MAX_DISTANCE = 512;

    private static final double WORLD_EDGE = 29_999_984;

    void validate(String where) {
        if (!(Math.abs(x) <= WORLD_EDGE) || !(Math.abs(z) <= WORLD_EDGE) || !(Math.abs(y) <= 2032)) {
            throw new IllegalStateException(where + " has a place outside of the world");
        }
        if (yaw != null && !Float.isFinite(yaw)) throw new IllegalStateException(where + " looks nowhere");
    }
}
