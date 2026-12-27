package com.storynpcs.domain.worldevent;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;

/** Some enemies of one kind that come together. */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class EventSquad {

    public static final int MAX_COUNT = 100;

    /** An NPC of this server, or a kind of mob such as {@code minecraft:zombie}. */
    @JsonProperty
    private NamespacedId id;

    /** For one player. More come for more players, unless {@link #fixed}. */
    @JsonProperty
    private int count = 1;

    /** Always exactly so many, as for a leader. */
    @JsonProperty
    private boolean fixed;

    /** They come so many seconds after the stage began. */
    @JsonProperty
    private int afterSeconds;

    /** ESCORT: they come when the way has reached this point of the route, counted from 1; 0 for the beginning. */
    @JsonProperty
    private int atPoint;

    /** Where they appear; without it somewhere around the middle. */
    @JsonProperty
    private EventPoint at;

    public EventSquad() {}

    public EventSquad(NamespacedId id, int count) {
        this.id = id;
        setCount(count);
    }

    public NamespacedId getId() { return id; }
    public void setId(NamespacedId id) { this.id = id; }

    public int getCount() { return count; }
    public void setCount(int count) { this.count = Checks.number(count, 1, MAX_COUNT, "count"); }

    public boolean isFixed() { return fixed; }
    public void setFixed(boolean fixed) { this.fixed = fixed; }

    public int getAfterSeconds() { return afterSeconds; }
    public void setAfterSeconds(int seconds) {
        this.afterSeconds = Checks.number(seconds, 0, EventStage.MAX_SECONDS, "afterSeconds");
    }

    public int getAtPoint() { return atPoint; }
    public void setAtPoint(int point) { this.atPoint = Checks.number(point, 0, EventStage.MAX_ROUTE, "atPoint"); }

    public EventPoint getAt() { return at; }
    public void setAt(EventPoint at) { this.at = at; }
}
