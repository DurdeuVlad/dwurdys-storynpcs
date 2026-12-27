package com.storynpcs.domain.dungeon;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.worldevent.EventPoint;

/**
 * A place to stand in a dungeon, counted from the corner of the land of a copy, see {@link Dungeon}.
 *
 * @param yaw which way to look, as the game counts it: 0 is south, 90 is west
 */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public record DungeonSpot(@JsonInclude(JsonInclude.Include.ALWAYS) double x,
                          @JsonInclude(JsonInclude.Include.ALWAYS) double y,
                          @JsonInclude(JsonInclude.Include.ALWAYS) double z, float yaw) {

    @JsonCreator
    public DungeonSpot(@JsonProperty(value = "x", required = true) double x,
                       @JsonProperty(value = "y", required = true) double y,
                       @JsonProperty(value = "z", required = true) double z,
                       @JsonProperty("yaw") float yaw) {
        EventPoint checked = new EventPoint(x, y, z);
        this.x = checked.x();
        this.y = checked.y();
        this.z = checked.z();
        this.yaw = Float.isFinite(yaw) ? yaw % 360 : 0;
    }
}
