package com.storynpcs.domain.animation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Optional;

/** Animations as JSON, for the way between server and client. */
public final class NpcAnimationSerde {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private NpcAnimationSerde() {}

    public static String toJson(NpcAnimation animation) {
        try {
            return MAPPER.writeValueAsString(animation);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to write the animation " + animation.getId(), e);
        }
    }

    /** Empty when the text is no animation that could be played. */
    public static Optional<NpcAnimation> fromJson(String json) {
        if (json == null || json.isBlank()) return Optional.empty();
        try {
            return Optional.ofNullable(MAPPER.readValue(json, NpcAnimation.class))
                    .filter(animation -> animation.getId() != null && !animation.validate().hasErrors());
        } catch (JsonProcessingException e) {
            return Optional.empty();
        }
    }
}
