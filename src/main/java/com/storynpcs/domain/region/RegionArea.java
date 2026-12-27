package com.storynpcs.domain.region;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

/** A box of blocks; both corners belong to it. Any two opposite corners will do. */
public record RegionArea(int x1, int y1, int z1, int x2, int y2, int z2) {

    /** Below and above every world: an area between them reaches from the bottom to the top. */
    public static final int LOWEST = -2032;
    public static final int HIGHEST = 2031;

    /** As far as the world goes. */
    private static final int FARTHEST = 30_000_000;

    @JsonCreator
    public RegionArea(@JsonProperty(value = "x1", required = true) int x1,
                      @JsonProperty(value = "y1", required = true) int y1,
                      @JsonProperty(value = "z1", required = true) int z1,
                      @JsonProperty(value = "x2", required = true) int x2,
                      @JsonProperty(value = "y2", required = true) int y2,
                      @JsonProperty(value = "z2", required = true) int z2) {
        this.x1 = checked(Math.min(x1, x2));
        this.y1 = checked(Math.min(y1, y2));
        this.z1 = checked(Math.min(z1, z2));
        this.x2 = checked(Math.max(x1, x2));
        this.y2 = checked(Math.max(y1, y2));
        this.z2 = checked(Math.max(z1, z2));
    }

    private static int checked(int coordinate) {
        if (Math.abs((long) coordinate) > FARTHEST) {
            throw new IllegalArgumentException("a corner must be within " + FARTHEST + " blocks of the middle of the world");
        }
        return coordinate;
    }

    @JsonIgnore
    public boolean isWholeHeight() { return y1 <= LOWEST && y2 >= HIGHEST; }

    public boolean contains(int x, int y, int z) {
        return x >= x1 && x <= x2 && y >= y1 && y <= y2 && z >= z1 && z <= z2;
    }

    public boolean touchesChunk(int chunkX, int chunkZ) {
        return x1 >> 4 <= chunkX && x2 >> 4 >= chunkX && z1 >> 4 <= chunkZ && z2 >> 4 >= chunkZ;
    }

    /** In blocks; as a decimal, because a region can span the world. */
    double volume() { return (x2 - x1 + 1.0) * (y2 - y1 + 1.0) * (z2 - z1 + 1.0); }
}
