package com.storynpcs.domain.job;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;

/** A potion effect that a job gives; amplifier 0 is level I. */
public record JobEffect(
        @JsonProperty(required = true) NamespacedId effect,
        @JsonProperty int amplifier) {

    public static final int MAX_AMPLIFIER = 9;

    public JobEffect {
        if (effect == null) throw new IllegalArgumentException("effect is required");
        if (amplifier < 0 || amplifier > MAX_AMPLIFIER) {
            throw new IllegalArgumentException("amplifier must be in [0," + MAX_AMPLIFIER + "]");
        }
    }
}
