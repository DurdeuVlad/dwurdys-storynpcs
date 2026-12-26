package com.storynpcs.editor.animation;

import com.storynpcs.domain.animation.AnimatedPart;
import com.storynpcs.domain.animation.FigurePose;
import com.storynpcs.domain.animation.Turn;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Where a human-shaped figure is on a screen that shows it from any side:
 * which part is under the mouse, and what dragging it there means for the
 * figure. Distances on the screen are in pixels of the interface.
 */
public final class FigureStage {

    /** Boxes of the parts around their joints: from and to, in pixels of the model. */
    private static final float[][] BOXES = {
            {-4, -8, -4, 4, 0, 4}, {-4, 0, -2, 4, 12, 2}, {-3, -2, -2, 1, 10, 2}, {-1, -2, -2, 3, 10, 2},
            {-2, 0, -2, 2, 12, 2}, {-2, 0, -2, 2, 12, 2}};
    /** The game draws models upside down and this many blocks above the ground. */
    private static final float MODEL_HEIGHT = 1.501f;
    /** So close to a joint, a small step of the mouse would be a big turn. */
    private static final float JOINT_RADIUS = 3;

    private float turn = 25;
    private float tilt = 6;
    private float x, y, scale = 1;

    /** Puts the feet of a standing figure on a point of the screen; {@code scale} is the size of a block. */
    public void place(float x, float y, float scale) {
        this.x = x;
        this.y = y;
        this.scale = scale;
    }

    public float x() { return x; }
    public float y() { return y; }
    public float scale() { return scale; }

    /** Looks at the figure from another side. */
    public void look(float turn, float tilt) {
        this.turn = turn % 360;
        this.tilt = Math.max(-80, Math.min(80, tilt));
    }

    public void lookFurther(double across, double down) {
        look(turn + (float) across, tilt + (float) down);
    }

    /** The view as the entity renderer wants it. */
    public Quaternionf view() {
        return new Quaternionf().rotateZ((float) Math.PI).rotateX((float) Math.toRadians(-tilt))
                .rotateY((float) Math.toRadians(turn));
    }

    /** From the space of the model to the screen. */
    private Matrix4f toScreen() {
        return new Matrix4f().translate(x, y, 0).scale(scale, scale, -scale).rotate(view())
                .scale(-1, -1, 1).translate(0, -MODEL_HEIGHT, 0).scale(1 / 16f);
    }

    private Matrix4f toScreen(FigurePose pose, AnimatedPart part) {
        Vector3f joint = pose.position(part);
        Vector3f angles = pose.angles(part);
        return toScreen().translate(joint).rotateZYX(angles.z, angles.y, angles.x);
    }

    /** The point a part turns around; the hips for the whole figure. */
    public Vector3f joint(FigurePose pose, AnimatedPart part) {
        if (part != AnimatedPart.WHOLE && part != AnimatedPart.BODY) {
            return toScreen().transformPosition(new Vector3f(pose.position(part)));
        }
        Vector3f hips = new Vector3f(pose.position(AnimatedPart.RIGHT_LEG))
                .add(pose.position(AnimatedPart.LEFT_LEG)).mul(0.5f);
        return toScreen().transformPosition(hips);
    }

    /** The eight corners of a part; two of them share an edge when their numbers differ in one bit. */
    public Vector3f[] corners(FigurePose pose, AnimatedPart part) {
        Matrix4f place = toScreen(pose, part);
        float[] box = BOXES[part.ordinal()];
        Vector3f[] corners = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            corners[i] = place.transformPosition(new Vector3f(box[(i & 1) == 0 ? 0 : 3],
                    box[(i & 2) == 0 ? 1 : 4], box[(i & 4) == 0 ? 2 : 5]));
        }
        return corners;
    }

    /** The part under the mouse, the one in front if there are several; null beside the figure. */
    public AnimatedPart partAt(FigurePose pose, double mouseX, double mouseY) {
        AnimatedPart nearest = null;
        float front = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < AnimatedPart.LIMBS; i++) {
            AnimatedPart part = AnimatedPart.values()[i];
            Matrix4f inside = toScreen(pose, part).invert();
            Vector3f from = inside.transformPosition(new Vector3f((float) mouseX, (float) mouseY, 0));
            Vector3f along = inside.transformDirection(new Vector3f(0, 0, 1));
            float hit = front(BOXES[i], from, along);
            if (hit > front) {
                front = hit;
                nearest = part;
            }
        }
        return nearest;
    }

    /** How far towards the viewer the line leaves the box; negative infinity when it misses. */
    private static float front(float[] box, Vector3f from, Vector3f along) {
        float enter = Float.NEGATIVE_INFINITY;
        float leave = Float.POSITIVE_INFINITY;
        for (int axis = 0; axis < 3; axis++) {
            float step = along.get(axis);
            float low = box[axis] - from.get(axis);
            float high = box[axis + 3] - from.get(axis);
            if (Math.abs(step) < 1e-6f) {
                if (low > 0 || high < 0) return Float.NEGATIVE_INFINITY;
                continue;
            }
            enter = Math.max(enter, Math.min(low / step, high / step));
            leave = Math.min(leave, Math.max(low / step, high / step));
        }
        return enter <= leave ? leave : Float.NEGATIVE_INFINITY;
    }

    /** Degrees, clockwise on the screen, that the mouse has gone around a joint. */
    public static float around(Vector3f joint, double fromX, double fromY, double toX, double toY) {
        if (Math.hypot(fromX - joint.x, fromY - joint.y) < JOINT_RADIUS
                || Math.hypot(toX - joint.x, toY - joint.y) < JOINT_RADIUS) return 0;
        double angle = Math.toDegrees(Math.atan2(toY - joint.y, toX - joint.x)
                - Math.atan2(fromY - joint.y, fromX - joint.x));
        return (float) (angle > 180 ? angle - 360 : angle < -180 ? angle + 360 : angle);
    }

    /** A turn on the screen, clockwise in degrees, as a turn in the space of the model. */
    public Matrix3f turnInModel(float degrees) {
        Matrix3f view = toScreen().get3x3(new Matrix3f());
        return new Matrix3f(view).invert().mul(new Matrix3f().rotationZ((float) Math.toRadians(degrees))).mul(view);
    }

    /** A way on the screen as a {@code move} of the figure: pixels to its left, up and forward. */
    public Turn moveInModel(double across, double down) {
        Vector3f moved = toScreen().invert().transformDirection(new Vector3f((float) across, (float) down, 0));
        return new Turn(moved.x, -moved.y, -moved.z);
    }
}
