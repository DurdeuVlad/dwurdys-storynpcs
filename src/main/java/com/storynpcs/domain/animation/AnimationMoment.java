package com.storynpcs.domain.animation;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;

/** When an NPC plays one of its animations by itself. */
public enum AnimationMoment {
    STANDING, WALKING,
    /** From the click of a player until the conversation or the shop is closed. */
    TALKING,
    /** With every blow or shot. */
    ATTACKING,
    /** With every stroke of its job: building, farming, healing, handing something over. */
    WORKING;

    @JsonValue
    public String wire() { return name().toLowerCase(Locale.ROOT); }

    @JsonCreator
    public static AnimationMoment fromWire(String value) {
        for (AnimationMoment moment : values()) {
            if (moment.wire().equals(value == null ? "" : value.trim().toLowerCase(Locale.ROOT))) return moment;
        }
        throw new IllegalArgumentException("unknown moment '" + value
                + "' - expected one of: standing, walking, talking, attacking, working");
    }
}
