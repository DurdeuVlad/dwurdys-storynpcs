package com.storynpcs.domain.npc;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;

/** Parts of a human body that can have a size of their own; arms and legs go in pairs. */
public enum NpcBodyLimb {
    HEAD, BODY, ARMS, LEGS;

    @JsonValue
    public String wire() { return name().toLowerCase(Locale.ROOT); }

    @JsonCreator
    public static NpcBodyLimb fromWire(String value) {
        for (NpcBodyLimb limb : values()) {
            if (value != null && limb.wire().equalsIgnoreCase(value.trim())) return limb;
        }
        throw new IllegalArgumentException("body scale part must be head, body, arms or legs (got '" + value + "')");
    }
}
