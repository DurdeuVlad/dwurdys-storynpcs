package com.storynpcs.domain.animation;

import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * Where the six parts of a human-shaped model are and how they are turned. An
 * animation is laid over the natural pose: a bent body takes the head and the
 * arms along, and turning the whole figure takes everything along.
 *
 * <p>In model space x points to the figure's left, y down and z to its back;
 * 16 pixels are a block. Angles are radians, applied in the order z, y, x.
 */
public final class FigurePose {

    /** The figure bends and turns around its hips. */
    private static final float HIPS_Y = 12;
    private static final float[][] REST = {
            {0, 0, 0}, {0, 0, 0}, {-5, 2, 0}, {5, 2, 0}, {-1.9f, 12, 0}, {1.9f, 12, 0}};

    private final Vector3f[] position = new Vector3f[AnimatedPart.LIMBS];
    private final Vector3f[] angles = new Vector3f[AnimatedPart.LIMBS];
    private final Matrix3f body = new Matrix3f();
    private final Matrix3f whole = new Matrix3f();
    private final Matrix3f own = new Matrix3f();

    public FigurePose() {
        for (int i = 0; i < AnimatedPart.LIMBS; i++) {
            position[i] = new Vector3f();
            angles[i] = new Vector3f();
        }
        rest();
    }

    /** Standing straight, with the arms down. */
    public void rest() {
        for (int i = 0; i < AnimatedPart.LIMBS; i++) {
            position[i].set(REST[i][0], REST[i][1], REST[i][2]);
            angles[i].zero();
        }
    }

    /** The joint a part turns around. Change it to set the natural pose, before {@link #apply}. */
    public Vector3f position(AnimatedPart part) { return position[part.ordinal()]; }
    public Vector3f angles(AnimatedPart part) { return angles[part.ordinal()]; }

    public void apply(AnimationFrame frame) {
        for (int i = 0; i < AnimatedPart.LIMBS; i++) {
            float weight = frame.weight[i];
            if (i == AnimatedPart.BODY.ordinal() || weight <= 0) continue;
            Vector3f natural = angles[i];
            natural.set(mix(natural.x, frame.turn[i][0], weight), mix(natural.y, frame.turn[i][1], weight),
                    mix(natural.z, frame.turn[i][2], weight));
        }
        if (frame.weight(AnimatedPart.BODY) > 0) {
            rotation(frame, AnimatedPart.BODY, body);
            for (AnimatedPart part : AnimatedPart.values()) {
                if (part == AnimatedPart.BODY || part.followsBody()) carry(part.ordinal(), body);
            }
        }
        float weight = frame.weight(AnimatedPart.WHOLE);
        if (weight > 0) {
            rotation(frame, AnimatedPart.WHOLE, whole);
            for (int i = 0; i < AnimatedPart.LIMBS; i++) {
                carry(i, whole);
                position[i].add(frame.move[0] * weight, -frame.move[1] * weight, -frame.move[2] * weight);
            }
        }
    }

    /**
     * The numbers that a part has after it was turned by hand.
     * @param pose what it was turned from
     * @param by   the turn as one sees it, in the space of the model
     * @param last the numbers it had a moment ago; the new ones go on from there, also past half a circle
     */
    public static Turn turned(AnimationPose pose, AnimatedPart part, Matrix3f by, Turn last) {
        Matrix3f carrier = part == AnimatedPart.WHOLE ? new Matrix3f()
                : rotation(pose.turnOf(AnimatedPart.WHOLE));
        if (part.followsBody()) carrier.mul(rotation(pose.turnOf(AnimatedPart.BODY)));
        Matrix3f result = new Matrix3f(carrier).transpose().mul(by).mul(carrier).mul(rotation(pose.turnOf(part)));
        Vector3f found = result.getEulerAnglesZYX(new Vector3f());
        float x = (float) Math.toDegrees(found.x);
        float y = (float) Math.toDegrees(found.y);
        float z = (float) Math.toDegrees(found.z);
        // Every direction can be written in two ways; the one closer to the last numbers keeps the sliders calm.
        Turn one = near(last, x, y, z);
        Turn other = near(last, x + 180, 180 - y, z + 180);
        return distance(last, one) <= distance(last, other) ? one : other;
    }

    private static Matrix3f rotation(Turn turn) {
        return new Matrix3f().rotationZYX((float) Math.toRadians(turn.z()), (float) Math.toRadians(turn.y()),
                (float) Math.toRadians(turn.x()));
    }

    private static Turn near(Turn old, float x, float y, float z) {
        return new Turn(old.x() + AnimationFrame.around(x - old.x()), old.y() + AnimationFrame.around(y - old.y()),
                old.z() + AnimationFrame.around(z - old.z()));
    }

    private static float distance(Turn a, Turn b) {
        return Math.abs(a.x() - b.x()) + Math.abs(a.y() - b.y()) + Math.abs(a.z() - b.z());
    }

    private static float mix(float natural, float degrees, float weight) {
        return natural + (float) Math.toRadians(AnimationFrame.around(degrees - (float) Math.toDegrees(natural))) * weight;
    }

    private static void rotation(AnimationFrame frame, AnimatedPart part, Matrix3f out) {
        out.rotationZYX(part(frame, part, 2), part(frame, part, 1), part(frame, part, 0));
    }

    private static float part(AnimationFrame frame, AnimatedPart part, int axis) {
        return (float) Math.toRadians(AnimationFrame.around(frame.turn(part, axis))) * frame.weight(part);
    }

    /** Turns a part around the hips, as if it were fixed to what turns. */
    private void carry(int part, Matrix3f rotation) {
        Vector3f at = position[part];
        at.y -= HIPS_Y;
        rotation.transform(at);
        at.y += HIPS_Y;
        Vector3f turned = angles[part];
        own.rotationZYX(turned.z, turned.y, turned.x);
        rotation.mul(own, own);
        own.getEulerAnglesZYX(turned);
    }
}
