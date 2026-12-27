package com.storynpcs.domain.boss;

import java.util.ArrayList;
import java.util.List;

/**
 * Cuts a mark on the ground into flat pieces, one for each block it covers, so that it can lie on
 * stairs and slopes. Polygons are {@code x, z, x, z, ...}, in blocks from the start of the shape.
 */
public final class MarkGeometry {

    private static final double DEGREES_PER_EDGE = 7.5;

    private MarkGeometry() {}

    /** The shape as convex polygons without overlap. */
    public static List<double[]> polygons(BossShape shape) {
        double size = shape.size();
        return switch (shape.kind()) {
            case CIRCLE -> List.of(fan(false, size, 0, 360));
            case LINE -> {
                double half = shape.spread() / 2;
                yield List.of(turned(shape.yaw(), new double[] {-half, 0, half, 0, half, size, -half, size}));
            }
            case CONE -> {
                double half = shape.spread() / 2;
                if (shape.spread() >= 360) yield List.of(fan(false, size, 0, 360));
                // Two halves, because a wide cone alone is not convex.
                yield List.of(fan(true, size, shape.yaw() + 90 - half, half), fan(true, size, shape.yaw() + 90, half));
            }
        };
    }

    /** Yaw 0 looks along z, so the angle of a direction is its yaw and a quarter turn. */
    private static double[] fan(boolean fromTheMiddle, double size, double start, double degrees) {
        int edges = Math.max(1, (int) Math.ceil(degrees / DEGREES_PER_EDGE));
        int points = fromTheMiddle ? edges + 2 : edges;
        double[] fan = new double[points * 2];
        int at = fromTheMiddle ? 2 : 0;
        for (int i = 0; at < fan.length; i++, at += 2) {
            double angle = Math.toRadians(start + degrees * i / edges);
            fan[at] = Math.cos(angle) * size;
            fan[at + 1] = Math.sin(angle) * size;
        }
        return fan;
    }

    private static double[] turned(double yaw, double[] points) {
        double angle = Math.toRadians(yaw);
        for (int i = 0; i < points.length; i += 2) {
            double x = points[i];
            double z = points[i + 1];
            points[i] = x * Math.cos(angle) - z * Math.sin(angle);
            points[i + 1] = x * Math.sin(angle) + z * Math.cos(angle);
        }
        return points;
    }

    /** The part of a convex polygon inside a square of one block, or null when they do not touch. */
    public static double[] cut(double[] polygon, double x, double z) {
        double[] left = side(polygon, 0, x, 1);
        left = side(left, 0, x + 1, -1);
        left = side(left, 1, z, 1);
        left = side(left, 1, z + 1, -1);
        return left.length < 6 ? null : left;
    }

    /** Keeps what is on one side of an axis-aligned line. */
    private static double[] side(double[] polygon, int axis, double line, int keep) {
        if (polygon.length == 0) return polygon;
        List<double[]> kept = new ArrayList<>();
        int points = polygon.length / 2;
        for (int i = 0; i < points; i++) {
            double ax = polygon[2 * i], az = polygon[2 * i + 1];
            int next = (i + 1) % points;
            double bx = polygon[2 * next], bz = polygon[2 * next + 1];
            double a = keep * ((axis == 0 ? ax : az) - line);
            double b = keep * ((axis == 0 ? bx : bz) - line);
            if (a >= 0) kept.add(new double[] {ax, az});
            if (a > 0 && b < 0 || a < 0 && b > 0) {
                double t = a / (a - b);
                kept.add(new double[] {ax + (bx - ax) * t, az + (bz - az) * t});
            }
        }
        double[] result = new double[kept.size() * 2];
        for (int i = 0; i < kept.size(); i++) {
            result[2 * i] = kept.get(i)[0];
            result[2 * i + 1] = kept.get(i)[1];
        }
        return result;
    }
}
