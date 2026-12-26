package com.storynpcs.domain.animation;

/** How an animation holds the figure at one moment. */
public final class AnimationFrame {

    /** Per part, how much the animation decides over the natural movement: 0 is nothing, 1 is all. */
    final float[] weight = new float[AnimatedPart.values().length];
    /** Per part, the degrees around x, y and z. */
    final float[][] turn = new float[AnimatedPart.values().length][3];
    /** Pixels to the figure's left, up and forward. */
    final float[] move = new float[3];

    public float weight(AnimatedPart part) { return weight[part.ordinal()]; }
    public float turn(AnimatedPart part, int axis) { return turn[part.ordinal()][axis]; }
    public float move(int axis) { return move[axis]; }

    public boolean isNatural() {
        for (float one : weight) if (one > 0) return false;
        return true;
    }

    /** Gives a part back to the natural movement: {@code left} is how much the animation still decides. */
    public void fade(AnimatedPart part, float left) { weight[part.ordinal()] *= left; }

    /** As it is now, whatever happens to this one later. */
    public AnimationFrame copy() {
        AnimationFrame copy = new AnimationFrame();
        for (int part = 0; part < weight.length; part++) {
            copy.weight[part] = weight[part];
            copy.turn[part] = turn[part].clone();
        }
        System.arraycopy(move, 0, copy.move, 0, move.length);
        return copy;
    }

    void clear() { java.util.Arrays.fill(weight, 0); }

    void set(AnimationFrame other) { blend(other, other, 1); }

    /** Takes the state on the way from one frame to another, {@code t} from 0 to 1. Either may be this one. */
    void blend(AnimationFrame from, AnimationFrame to, float t) {
        for (int part = 0; part < weight.length; part++) {
            float before = from.weight[part];
            float after = to.weight[part];
            // Out of the natural movement, only the weight grows: the pose itself is there from the start.
            float along = before <= 0 ? 1 : after <= 0 ? 0 : t;
            for (int axis = 0; axis < 3; axis++) {
                turn[part][axis] = from.turn[part][axis] + around(to.turn[part][axis] - from.turn[part][axis]) * along;
                if (part == AnimatedPart.WHOLE.ordinal()) move[axis] = mix(from.move[axis], to.move[axis], along);
            }
            weight[part] = mix(before, after, t);
        }
    }

    /** The shorter way around: a figure that has turned a full circle has nothing to turn back. */
    static float around(float degrees) {
        float rest = degrees % 360;
        return rest > 180 ? rest - 360 : rest < -180 ? rest + 360 : rest;
    }

    private static float mix(float from, float to, float t) { return from + (to - from) * t; }
}
