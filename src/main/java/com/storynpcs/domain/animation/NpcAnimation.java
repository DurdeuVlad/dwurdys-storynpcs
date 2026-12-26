package com.storynpcs.domain.animation;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * An animation for human-shaped NPCs, made of poses that the figure moves
 * through. A part that no pose names keeps its natural movement, so an NPC can
 * wave while it walks and still look at the player.
 */
public final class NpcAnimation {

    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_POSES = 60;
    public static final int MAX_NAME = 64;
    /** Ten seconds into a pose, and a minute in it. */
    public static final int MAX_TICKS = 200;
    public static final int MAX_HOLD = 1200;
    /** Two full turns, for spins. */
    public static final int MAX_DEGREES = 720;
    /** Four blocks. */
    public static final int MAX_MOVE = 64;

    @JsonProperty
    private int schemaVersion = SCHEMA_VERSION;

    @JsonProperty(required = true)
    private NamespacedId id;

    @JsonProperty
    private String name = "";

    @JsonProperty
    private Playback playback = Playback.REPEAT;

    @JsonProperty
    private List<AnimationPose> poses = new ArrayList<>();

    public NpcAnimation() {}

    public NpcAnimation(NamespacedId id, String name, Playback playback) {
        this.id = id;
        setName(name);
        this.playback = playback;
    }

    public int getSchemaVersion() { return schemaVersion; }
    public void setSchemaVersion(int schemaVersion) { this.schemaVersion = schemaVersion; }
    public NamespacedId getId() { return id; }
    public void setId(NamespacedId id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name == null ? "" : name; }
    public Playback getPlayback() { return playback; }
    public void setPlayback(Playback playback) { this.playback = playback == null ? Playback.REPEAT : playback; }
    public List<AnimationPose> getPoses() { return Collections.unmodifiableList(poses); }
    public void setPoses(List<AnimationPose> poses) {
        this.poses = poses == null ? new ArrayList<>() : new ArrayList<>(poses);
    }

    public NpcAnimation add(AnimationPose pose) {
        poses.add(pose);
        return this;
    }

    /** The name to show; the id stands in for a missing one. */
    public String label() { return !name.isBlank() ? name : id == null ? "" : id.getPath(); }

    /** Ticks from the start to the end of the last pose; at least one. */
    public int length() {
        int sum = 0;
        for (AnimationPose pose : poses) sum += pose.getTicks() + pose.getHold();
        return Math.max(1, sum);
    }

    /** Whether the animation moves this part; the others keep their natural movement. */
    public boolean uses(AnimatedPart part) {
        for (AnimationPose pose : poses) {
            if (pose.getParts().containsKey(part) || part == AnimatedPart.WHOLE && pose.getMove() != null) return true;
        }
        return false;
    }

    public NpcAnimation copy() {
        NpcAnimation copy = new NpcAnimation(id, name, playback);
        for (AnimationPose pose : poses) copy.poses.add(pose.copy());
        return copy;
    }

    public ValidationResult validate() {
        ValidationResult result = ValidationResult.valid();
        if (name.length() > MAX_NAME) {
            result.addError("ANIMATION_NAME_TOO_LONG", "The name is longer than " + MAX_NAME + " characters");
        }
        if (poses.isEmpty()) result.addError("ANIMATION_EMPTY", "An animation needs at least one pose");
        if (poses.size() > MAX_POSES) {
            result.addError("ANIMATION_TOO_LONG", poses.size() + " poses are more than " + MAX_POSES);
        }
        for (int i = 0; i < poses.size(); i++) validate(poses.get(i), "Pose " + (i + 1), result);
        return result;
    }

    private static void validate(AnimationPose pose, String which, ValidationResult result) {
        if (pose == null) {
            result.addError("ANIMATION_POSE_EMPTY", which + " is empty");
            return;
        }
        if (pose.getTicks() < 0 || pose.getTicks() > MAX_TICKS) {
            result.addError("ANIMATION_BAD_TIME", which + ": 'ticks' must be from 0 to " + MAX_TICKS);
        }
        if (pose.getHold() < 0 || pose.getHold() > MAX_HOLD) {
            result.addError("ANIMATION_BAD_TIME", which + ": 'hold' must be from 0 to " + MAX_HOLD);
        }
        pose.getParts().forEach((part, turn) -> {
            if (!turn.within(MAX_DEGREES)) {
                result.addError("ANIMATION_BAD_TURN", which + ": '" + part.wire() + "' must stay within "
                        + MAX_DEGREES + " degrees");
            }
        });
        if (pose.getMove() != null && !pose.getMove().within(MAX_MOVE)) {
            result.addError("ANIMATION_BAD_MOVE", which + ": 'move' must stay within " + MAX_MOVE + " pixels");
        }
    }
}
