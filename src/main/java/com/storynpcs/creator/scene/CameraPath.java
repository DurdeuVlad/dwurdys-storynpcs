package com.storynpcs.creator.scene;

import java.util.List;
import java.util.function.Function;
import java.util.function.IntToDoubleFunction;

/** Where the camera is between its shots. */
public final class CameraPath {

    public record Pose(double x, double y, double z, float yaw, float pitch) {}

    /** A place in the world. */
    public record Point(double x, double y, double z) {}

    private final List<CameraShot> shots;

    /** @param shots in the order of time, at least one */
    public CameraPath(List<CameraShot> shots) { this.shots = List.copyOf(shots); }

    /** The shot that began last. */
    public int shotAt(double seconds) {
        int at = 0;
        while (at + 1 < shots.size() && shots.get(at + 1).atSeconds() <= seconds) at++;
        return at;
    }

    /** What is read below the picture now; a shot without a text leaves the one before. */
    public String textAt(double seconds) {
        for (int at = shotAt(seconds); at >= 0; at--) {
            if (!shots.get(at).text().isEmpty()) return shots.get(at).text().equals("-") ? "" : shots.get(at).text();
        }
        return "";
    }

    /** @param eyes where somebody named in {@link CameraShot#lookAt()} has their eyes; null when they are not there */
    public Pose at(double seconds, Function<String, Point> eyes) {
        int from = shotAt(seconds);
        boolean flies = from + 1 < shots.size() && shots.get(from + 1).move() != CameraShot.Move.CUT;
        double x = value(seconds, from, i -> shots.get(i).x());
        double y = value(seconds, from, i -> shots.get(i).y());
        double z = value(seconds, from, i -> shots.get(i).z());
        float[] first = direction(shots.get(from), x, y, z, eyes);
        if (!flies) return new Pose(x, y, z, first[0], first[1]);
        float[] next = direction(shots.get(from + 1), x, y, z, eyes);
        double part = (seconds - shots.get(from).atSeconds()) / (shots.get(from + 1).atSeconds() - shots.get(from).atSeconds());
        part = Math.max(0, Math.min(1, part));
        if (shots.get(from + 1).move() == CameraShot.Move.SMOOTH) part = part * part * (3 - 2 * part);
        return new Pose(x, y, z, (float) (first[0] + part * turn(first[0], next[0])), (float) (first[1] + part * (next[1] - first[1])));
    }

    /** The shorter way round. */
    private static double turn(double from, double to) { return ((to - from) % 360 + 540) % 360 - 180; }

    private static float[] direction(CameraShot shot, double x, double y, double z, Function<String, Point> eyes) {
        Point at = shot.lookAt().isEmpty() ? null : eyes.apply(shot.lookAt());
        if (at == null) return new float[] {shot.yaw(), shot.pitch()};
        double dx = at.x() - x, dy = at.y() - y, dz = at.z() - z;
        return new float[] {(float) (Math.toDegrees(Math.atan2(dz, dx)) - 90), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)))};
    }

    private double value(double seconds, int from, IntToDoubleFunction of) {
        double start = of.applyAsDouble(from);
        if (from + 1 >= shots.size() || shots.get(from + 1).move() == CameraShot.Move.CUT) return start;
        double end = of.applyAsDouble(from + 1);
        double lasts = shots.get(from + 1).atSeconds() - shots.get(from).atSeconds();
        double part = Math.max(0, Math.min(1, (seconds - shots.get(from).atSeconds()) / lasts));
        if (shots.get(from + 1).move() == CameraShot.Move.LINEAR) return start + part * (end - start);
        double leaving = speed(from, of) * lasts, arriving = speed(from + 1, of) * lasts;
        double two = part * part, three = two * part;
        return (2 * three - 3 * two + 1) * start + (three - 2 * two + part) * leaving
                + (3 * two - 2 * three) * end + (three - two) * arriving;
    }

    /** How fast it passes a shot, per second: not at all where a flight begins or ends, or where it stands still. */
    private double speed(int at, IntToDoubleFunction of) {
        if (at == 0 || at + 1 >= shots.size()) return 0;
        if (shots.get(at).move() != CameraShot.Move.SMOOTH || shots.get(at + 1).move() != CameraShot.Move.SMOOTH) return 0;
        double before = of.applyAsDouble(at) - of.applyAsDouble(at - 1), after = of.applyAsDouble(at + 1) - of.applyAsDouble(at);
        // Turning round or standing still: without this it would swing past the shot.
        if (before * after <= 0) return 0;
        return (before + after) / (shots.get(at + 1).atSeconds() - shots.get(at - 1).atSeconds());
    }
}
