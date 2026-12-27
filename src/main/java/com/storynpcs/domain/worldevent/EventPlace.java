package com.storynpcs.domain.worldevent;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;

/** Where an event happens: in a region, around a spot, or close to one of the players. */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class EventPlace {

    public static final int MIN_RADIUS = 8;
    public static final int MAX_RADIUS = 256;
    public static final int MAX_DISTANCE = 128;
    private static final NamespacedId OVERWORLD = NamespacedId.of("minecraft:overworld");

    /** The event is in this region; with {@link #nearPlayer} it looks for a player there. */
    @JsonProperty
    private NamespacedId region;

    /** Without a region: the dimension that {@link #at} is in. */
    @JsonProperty
    private NamespacedId dimension = OVERWORLD;

    /** The middle of the event. In a region it may be left out, and is then the middle of its first area. */
    @JsonProperty
    private EventPoint at;

    /** Each time somewhere else: a random player is chosen, and the event begins near them. */
    @JsonProperty
    private boolean nearPlayer;

    /** With {@link #nearPlayer}: how many blocks away from that player. */
    @JsonProperty
    private int distance = 32;

    /** Who is this near takes part. In a region everybody inside does as well. */
    @JsonProperty
    private int radius = 48;

    /** How far from the middle enemies appear that have no place of their own. */
    @JsonProperty
    private int enemyDistance = 24;

    public NamespacedId getRegion() { return region; }
    public void setRegion(NamespacedId region) { this.region = region; }

    public NamespacedId getDimension() { return dimension; }
    public void setDimension(NamespacedId dimension) { this.dimension = dimension == null ? OVERWORLD : dimension; }

    public EventPoint getAt() { return at; }
    public void setAt(EventPoint at) { this.at = at; }

    public boolean isNearPlayer() { return nearPlayer; }
    public void setNearPlayer(boolean nearPlayer) { this.nearPlayer = nearPlayer; }

    public int getDistance() { return distance; }
    public void setDistance(int distance) { this.distance = Checks.number(distance, 0, MAX_DISTANCE, "distance"); }

    public int getRadius() { return radius; }
    public void setRadius(int radius) { this.radius = Checks.number(radius, MIN_RADIUS, MAX_RADIUS, "radius"); }

    public int getEnemyDistance() { return enemyDistance; }
    public void setEnemyDistance(int blocks) {
        this.enemyDistance = Checks.number(blocks, 0, MAX_DISTANCE, "enemyDistance");
    }
}
