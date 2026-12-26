package com.storynpcs.domain.animation;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Three numbers of a pose, written as {@code [x, y, z]}: the degrees a part is
 * turned around each axis of the model, or the pixels the figure is moved.
 */
public record Turn(float x, float y, float z) {

    public static final Turn NONE = new Turn(0, 0, 0);

    @JsonCreator
    public static Turn of(List<Float> values) {
        if (values == null || values.size() != 3 || values.contains(null)) {
            throw new IllegalArgumentException("expected three numbers, like [0, 90, 0]");
        }
        return new Turn(values.get(0), values.get(1), values.get(2));
    }

    @JsonValue
    public List<BigDecimal> written() { return List.of(rounded(x), rounded(y), rounded(z)); }

    private static BigDecimal rounded(float value) {
        if (!Float.isFinite(value)) return BigDecimal.ZERO;
        BigDecimal short_ = BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros();
        return short_.scale() < 0 ? short_.setScale(0) : short_;
    }

    public float get(int axis) { return axis == 0 ? x : axis == 1 ? y : z; }

    public Turn with(int axis, float value) {
        return new Turn(axis == 0 ? value : x, axis == 1 ? value : y, axis == 2 ? value : z);
    }

    /** The same turn on the other side of the figure. */
    public Turn mirrored() { return new Turn(x, y == 0 ? 0 : -y, z == 0 ? 0 : -z); }

    boolean within(float limit) {
        return Math.abs(x) <= limit && Math.abs(y) <= limit && Math.abs(z) <= limit; // false for NaN
    }
}
