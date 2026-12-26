package com.storynpcs.domain.npc;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.List;

/** Size of one {@link NpcBodyLimb} compared to a normal body, written as {@code [width, height, depth]}. */
public record NpcLimbScale(float width, float height, float depth) {

    public static final float MIN = 0.1f;
    public static final float MAX = 4.0f;
    public static final NpcLimbScale NORMAL = new NpcLimbScale(1, 1, 1);

    public NpcLimbScale {
        for (float side : new float[] {width, height, depth}) {
            if (!Float.isFinite(side) || side < MIN || side > MAX) {
                throw new IllegalArgumentException("bodyScale values must be between " + MIN + " and " + MAX);
            }
        }
    }

    @JsonCreator
    public static NpcLimbScale of(List<Float> sides) {
        if (sides == null || sides.size() != 3 || sides.contains(null)) {
            throw new IllegalArgumentException("bodyScale needs three numbers: [width, height, depth]");
        }
        return new NpcLimbScale(sides.get(0), sides.get(1), sides.get(2));
    }

    @JsonValue
    public List<Float> sides() { return List.of(width, height, depth); }
}
