package com.storynpcs.domain.animation;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;

/** How a figure moves into a pose. */
public enum Pace {
    /** Starts and stops gently. */
    SMOOTH,
    /** The same speed all the way. */
    STEADY,
    /** Gets faster and stops hard, like a blow. */
    SPEED_UP,
    /** Starts hard and comes to rest. */
    SLOW_DOWN,
    /** Waits, then is there at once. */
    JUMP;

    @JsonValue
    public String wire() { return name().toLowerCase(Locale.ROOT); }

    @JsonCreator
    public static Pace fromWire(String value) {
        for (Pace pace : values()) {
            if (pace.wire().equals(value == null ? "" : value.trim().toLowerCase(Locale.ROOT))) return pace;
        }
        throw new IllegalArgumentException("unknown pace '" + value
                + "' - expected one of: smooth, steady, speed_up, slow_down, jump");
    }

    /** How far along the movement is when {@code time} of it, from 0 to 1, has passed. */
    public float at(float time) {
        float t = Math.max(0, Math.min(1, time));
        return switch (this) {
            case SMOOTH -> t * t * (3 - 2 * t);
            case STEADY -> t;
            case SPEED_UP -> t * t;
            case SLOW_DOWN -> t * (2 - t);
            case JUMP -> t < 1 ? 0 : 1;
        };
    }
}
