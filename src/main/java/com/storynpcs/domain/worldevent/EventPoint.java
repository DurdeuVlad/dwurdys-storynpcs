package com.storynpcs.domain.worldevent;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/** A spot in the dimension of the event. */
public record EventPoint(double x, double y, double z) {

    /** As far as the world goes. */
    private static final double FARTHEST = 30_000_000;

    @JsonCreator
    public EventPoint(@JsonProperty(value = "x", required = true) double x,
                      @JsonProperty(value = "y", required = true) double y,
                      @JsonProperty(value = "z", required = true) double z) {
        this.x = checked(x);
        this.y = checked(y);
        this.z = checked(z);
    }

    private static double checked(double coordinate) {
        if (!(Math.abs(coordinate) <= FARTHEST)) {
            throw new IllegalArgumentException("a place must be within " + (int) FARTHEST + " blocks of the middle of the world");
        }
        return coordinate;
    }

    public double distanceTo(EventPoint other) {
        double dx = x - other.x, dy = y - other.y, dz = z - other.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
