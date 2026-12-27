package com.storynpcs.creator.scene;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;

import java.util.Locale;

/**
 * Where the camera of a scene is at one moment.
 *
 * @param atSeconds counted from the start of the scene
 * @param yaw       where it looks, as in commands: 0 is south, 90 is west
 * @param pitch     -90 is up, 90 is down
 * @param lookAt    follows an NPC, by its id, or "player", instead of {@code yaw} and {@code pitch}; empty for neither
 * @param move      how it gets here from the shot before
 * @param text      what is read below the picture from then on, until the next text; empty for nothing
 */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public record CameraShot(
        @JsonProperty @JsonInclude(JsonInclude.Include.ALWAYS) double atSeconds,
        @JsonProperty(required = true) @JsonInclude(JsonInclude.Include.ALWAYS) double x,
        @JsonProperty(required = true) @JsonInclude(JsonInclude.Include.ALWAYS) double y,
        @JsonProperty(required = true) @JsonInclude(JsonInclude.Include.ALWAYS) double z,
        @JsonProperty float yaw,
        @JsonProperty float pitch,
        @JsonProperty @JsonInclude(JsonInclude.Include.NON_EMPTY) String lookAt,
        @JsonProperty @JsonInclude(JsonInclude.Include.ALWAYS) Move move,
        @JsonProperty @JsonInclude(JsonInclude.Include.NON_EMPTY) String text) {

    public static final int MAX_TEXT = 256;

    public enum Move {
        /** It is here at once. */
        CUT,
        /** It flies here, starts and stops gently, and does not slow down at the shots in between. */
        SMOOTH,
        /** It flies here at one speed. */
        LINEAR;

        @JsonCreator
        public static Move fromString(String value) {
            return value == null ? null : valueOf(value.trim().toUpperCase(Locale.ROOT));
        }
    }

    public CameraShot {
        lookAt = lookAt == null ? "" : lookAt.trim();
        move = move == null ? Move.SMOOTH : move;
        text = text == null ? "" : text;
    }

    public CameraShot at(double seconds) { return new CameraShot(seconds, x, y, z, yaw, pitch, lookAt, move, text); }

    public CameraShot from(double x, double y, double z, float yaw, float pitch) {
        return new CameraShot(atSeconds, x, y, z, yaw, pitch, lookAt, move, text);
    }

    public CameraShot lookingAt(String somebody) { return new CameraShot(atSeconds, x, y, z, yaw, pitch, somebody, move, text); }

    public CameraShot moving(Move how) { return new CameraShot(atSeconds, x, y, z, yaw, pitch, lookAt, how, text); }

    public CameraShot saying(String words) { return new CameraShot(atSeconds, x, y, z, yaw, pitch, lookAt, move, words); }

    /** What is wrong with it, or {@code null}. */
    public String problem() {
        if (!(atSeconds >= 0 && atSeconds <= SceneCamera.MAX_SECONDS)) return "atSeconds must be from 0 to " + SceneCamera.MAX_SECONDS;
        if (!(Math.abs(x) <= 30_000_000 && Math.abs(z) <= 30_000_000 && Math.abs(y) <= 4096)) return "x, y and z must be a place in the world";
        if (!(pitch >= -90 && pitch <= 90) || !Float.isFinite(yaw)) return "yaw and pitch must be a direction";
        if (text.length() > MAX_TEXT) return "its text is longer than " + MAX_TEXT + " characters";
        return lookAt.isEmpty() || lookAt.equalsIgnoreCase(SceneStep.PLAYER) || lookAt.indexOf(':') > 0 && NamespacedId.parse(lookAt).isPresent()
                ? null : "lookAt needs the id of an NPC or \"player\"";
    }
}
