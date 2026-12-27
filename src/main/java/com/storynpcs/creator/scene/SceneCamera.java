package com.storynpcs.creator.scene;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.ValidationResult;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Turns a scene into a cutscene: players see it through a camera instead of their own eyes. */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class SceneCamera {

    public static final int MAX_SHOTS = 64;
    /** Nobody is kept from playing for longer. */
    public static final int MAX_SECONDS = 300;
    public static final int MAX_RADIUS = 128;
    /** How long the last picture stays when nothing else is said. */
    public static final double LAST_SHOT_SECONDS = 3;

    public enum Watchers {
        /** Every player near the place where the scene starts. */
        NEAR,
        /** Whoever started it; the nearest player when nobody did. */
        STARTER,
        /** That player and the members of their party who are near. */
        PARTY;

        @JsonCreator
        public static Watchers fromString(String value) {
            return value == null ? null : valueOf(value.trim().toUpperCase(Locale.ROOT));
        }
    }

    @JsonProperty
    private List<CameraShot> shots = new ArrayList<>();

    @JsonProperty
    private Watchers watchers = Watchers.NEAR;

    /** What "near" means, in blocks. */
    @JsonProperty
    private int radius = 32;

    /** When the camera lets go; 0 for a moment after the last shot. */
    @JsonProperty
    private double seconds;

    @JsonProperty
    private boolean skippable = true;

    /** Black bars above and below the picture. */
    @JsonProperty
    private boolean bars = true;

    /** The screen goes black for a moment at the start and at the end. */
    @JsonProperty
    private boolean fade = true;

    public SceneCamera() {}

    public SceneCamera(SceneCamera other) {
        this.shots = new ArrayList<>(other.shots);
        this.watchers = other.watchers;
        this.radius = other.radius;
        this.seconds = other.seconds;
        this.skippable = other.skippable;
        this.bars = other.bars;
        this.fade = other.fade;
    }

    /** Without a shot, the scene is one that players see with their own eyes. */
    @JsonIgnore
    public boolean isUsed() { return !shots.isEmpty(); }

    /** In the order of time. */
    public List<CameraShot> getShots() { return List.copyOf(shots); }
    public void setShots(List<CameraShot> shots) {
        List<CameraShot> sorted = new ArrayList<>(shots == null ? List.of() : shots);
        if (!sorted.contains(null)) sorted.sort(Comparator.comparingDouble(CameraShot::atSeconds));
        this.shots = sorted;
    }

    /** When the camera lets go, in seconds from the start of the scene. */
    public double length() {
        double last = shots.isEmpty() ? 0 : shots.get(shots.size() - 1).atSeconds();
        return Math.min(MAX_SECONDS, seconds > 0 ? seconds : last + LAST_SHOT_SECONDS);
    }

    public Watchers getWatchers() { return watchers; }
    public void setWatchers(Watchers watchers) { this.watchers = watchers == null ? Watchers.NEAR : watchers; }

    public int getRadius() { return radius; }
    public void setRadius(int radius) {
        if (radius < 1 || radius > MAX_RADIUS) throw new IllegalArgumentException("radius must be in [1," + MAX_RADIUS + "]");
        this.radius = radius;
    }

    public double getSeconds() { return seconds; }
    public void setSeconds(double seconds) {
        if (!(seconds >= 0 && seconds <= MAX_SECONDS)) throw new IllegalArgumentException("seconds must be in [0," + MAX_SECONDS + "]");
        this.seconds = seconds;
    }

    public boolean isSkippable() { return skippable; }
    public void setSkippable(boolean skippable) { this.skippable = skippable; }

    public boolean isBars() { return bars; }
    public void setBars(boolean bars) { this.bars = bars; }

    public boolean isFade() { return fade; }
    public void setFade(boolean fade) { this.fade = fade; }

    void validate(ValidationResult result) {
        if (shots.size() > MAX_SHOTS) result.addError("SCENE_OVER_BUDGET", shots.size() + " camera shots exceed " + MAX_SHOTS);
        for (int i = 0; i < shots.size(); i++) {
            CameraShot shot = shots.get(i);
            String problem = shot == null ? "is empty" : shot.problem();
            if (problem == null && seconds > 0 && shot.atSeconds() >= seconds) problem = "comes after the camera has let go, at " + seconds;
            if (problem == null && i > 0 && shot.atSeconds() == shots.get(i - 1).atSeconds()) problem = "is at the same second as the one before";
            if (problem != null) result.addError("SCENE_BAD_SHOT", "camera shot " + (i + 1) + " " + problem);
        }
    }

    @Override
    public String toString() {
        return shots + "|" + watchers + "|" + radius + "|" + seconds + "|" + skippable + "|" + bars + "|" + fade;
    }
}
