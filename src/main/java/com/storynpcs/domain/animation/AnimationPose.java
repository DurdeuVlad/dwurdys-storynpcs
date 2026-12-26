package com.storynpcs.domain.animation;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/** One pose of an animation, and how the figure gets into it. */
public final class AnimationPose {

    public static final int DEFAULT_TICKS = 10;

    /** Ticks it takes to get from the pose before into this one. */
    @JsonProperty
    private int ticks = DEFAULT_TICKS;

    /** Ticks the figure then stays like this. */
    @JsonProperty
    @JsonInclude(JsonInclude.Include.NON_DEFAULT)
    private int hold = 0;

    @JsonProperty
    private Pace pace = Pace.SMOOTH;

    /** Degrees around the x, y and z axis of the model; a part that is not named stands straight. */
    @JsonProperty
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private Map<AnimatedPart, Turn> parts = new EnumMap<>(AnimatedPart.class);

    /** Pixels (16 are a block) to the figure's left, up and forward. */
    @JsonProperty
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Turn move;

    public AnimationPose() {}

    public AnimationPose(int ticks) { this.ticks = ticks; }

    public int getTicks() { return ticks; }
    public void setTicks(int ticks) { this.ticks = ticks; }
    public int getHold() { return hold; }
    public void setHold(int hold) { this.hold = hold; }
    public Pace getPace() { return pace; }
    public void setPace(Pace pace) { this.pace = pace == null ? Pace.SMOOTH : pace; }

    public Map<AnimatedPart, Turn> getParts() { return Collections.unmodifiableMap(parts); }
    public void setParts(Map<AnimatedPart, Turn> parts) {
        this.parts = new EnumMap<>(AnimatedPart.class);
        if (parts != null) parts.forEach(this::turn);
    }

    public Turn getMove() { return move; }
    public void setMove(Turn move) { this.move = move; }

    public Turn turnOf(AnimatedPart part) { return parts.getOrDefault(part, Turn.NONE); }

    /** @return this pose, to add to it */
    public AnimationPose turn(AnimatedPart part, Turn turn) {
        if (part == null || turn == null) throw new IllegalArgumentException("a pose needs a part and its three numbers");
        parts.put(part, turn);
        return this;
    }

    /** @return this pose, to add to it */
    public AnimationPose move(Turn move) {
        this.move = move;
        return this;
    }

    public void release(AnimatedPart part) { parts.remove(part); }

    public AnimationPose copy() {
        AnimationPose copy = new AnimationPose(ticks);
        copy.hold = hold;
        copy.pace = pace;
        copy.parts.putAll(parts);
        copy.move = move;
        return copy;
    }

    /** Swaps left and right. */
    public void mirror() {
        Map<AnimatedPart, Turn> swapped = new EnumMap<>(AnimatedPart.class);
        parts.forEach((part, turn) -> swapped.put(part.mirrored(), turn.mirrored()));
        parts = swapped;
        if (move != null) move = move.with(0, move.x() == 0 ? 0 : -move.x());
    }
}
