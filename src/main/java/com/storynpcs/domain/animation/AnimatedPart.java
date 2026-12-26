package com.storynpcs.domain.animation;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;

/** What an animation can turn: the six parts of a human-shaped NPC, or all of it. */
public enum AnimatedPart {
    HEAD, BODY, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG,
    /** The whole figure, turned around its hips. */
    WHOLE;

    /** How many of the parts, from the first, are parts of the model. */
    public static final int LIMBS = 6;

    @JsonValue
    public String wire() { return name().toLowerCase(Locale.ROOT); }

    @JsonCreator
    public static AnimatedPart fromWire(String value) {
        for (AnimatedPart part : values()) {
            if (part.wire().equals(value == null ? "" : value.trim().toLowerCase(Locale.ROOT))) return part;
        }
        throw new IllegalArgumentException("unknown part '" + value
                + "' - expected one of: head, body, right_arm, left_arm, right_leg, left_leg, whole");
    }

    /** Hangs from its upper end, so turning it forward is the other way round than for the rest. */
    public boolean isLimb() {
        return this == RIGHT_ARM || this == LEFT_ARM || this == RIGHT_LEG || this == LEFT_LEG;
    }

    /** The bent body takes these along. */
    public boolean followsBody() { return this == HEAD || this == RIGHT_ARM || this == LEFT_ARM; }

    /** The same part on the other side; the part itself when there is only one. */
    public AnimatedPart mirrored() {
        return switch (this) {
            case RIGHT_ARM -> LEFT_ARM;
            case LEFT_ARM -> RIGHT_ARM;
            case RIGHT_LEG -> LEFT_LEG;
            case LEFT_LEG -> RIGHT_LEG;
            default -> this;
        };
    }
}
