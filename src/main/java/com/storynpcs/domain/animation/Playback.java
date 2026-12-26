package com.storynpcs.domain.animation;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;

/** What happens after the last pose. */
public enum Playback {
    /** Goes on with the first pose, until something stops it. */
    REPEAT,
    /** Goes back to what the NPC did before. */
    ONCE,
    /** Stays in the last pose, until something stops it. */
    STAY;

    @JsonValue
    public String wire() { return name().toLowerCase(Locale.ROOT); }

    @JsonCreator
    public static Playback fromWire(String value) {
        for (Playback playback : values()) {
            if (playback.wire().equals(value == null ? "" : value.trim().toLowerCase(Locale.ROOT))) return playback;
        }
        throw new IllegalArgumentException("unknown playback '" + value
                + "' - expected one of: repeat, once, stay");
    }
}
