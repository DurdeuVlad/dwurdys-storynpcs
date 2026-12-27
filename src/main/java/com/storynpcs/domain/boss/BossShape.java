package com.storynpcs.domain.boss;

/**
 * A mark on the ground: whoever stands on it when the attack lands is hit. The same shape is drawn
 * for the players and asked by the server, so what they see is what counts.
 *
 * @param x where the circle has its middle, and where the cone and the line begin
 * @param yaw which way the cone and the line go, as entities count it
 * @param size how far the circle or cone reaches; how long the line is
 * @param spread degrees of the cone, blocks across for the line
 */
public record BossShape(Kind kind, double x, double y, double z, float yaw, float size, float spread) {

    public enum Kind { CIRCLE, CONE, LINE }

    /** Slopes and steps count as the same ground, a tower or a cave below does not. */
    public static final double UP = 3.0;
    public static final double DOWN = 3.0;

    public static BossShape circle(double x, double y, double z, double radius) {
        return new BossShape(Kind.CIRCLE, x, y, z, 0, (float) radius, 360);
    }

    public static BossShape cone(double x, double y, double z, float yaw, double reach, double degrees) {
        return new BossShape(Kind.CONE, x, y, z, yaw, (float) reach, (float) degrees);
    }

    public static BossShape line(double x, double y, double z, float yaw, double length, double width) {
        return new BossShape(Kind.LINE, x, y, z, yaw, (float) length, (float) width);
    }

    /** Whether the feet at this place are on the mark. */
    public boolean contains(double px, double py, double pz) {
        return py <= y + UP && py >= y - DOWN && covers(px - x, pz - z);
    }

    /** @param dx from the start of the shape */
    private boolean covers(double dx, double dz) {
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (kind == Kind.CIRCLE) return distance <= size;
        double ahead = ahead(dx, dz);
        if (kind == Kind.LINE) return ahead >= 0 && ahead <= size && Math.abs(aside(dx, dz)) <= spread / 2;
        if (distance > size) return false;
        return spread >= 360 || distance < 1.0E-4
                || Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, ahead / distance)))) <= spread / 2;
    }

    /** How far somebody is along the way of the shape. */
    public double ahead(double dx, double dz) {
        double angle = Math.toRadians(yaw);
        return -Math.sin(angle) * dx + Math.cos(angle) * dz;
    }

    private double aside(double dx, double dz) {
        double angle = Math.toRadians(yaw);
        return Math.cos(angle) * dx + Math.sin(angle) * dz;
    }

    /** No part of the shape is farther than this from its x and z. */
    public double extent() { return kind == Kind.LINE ? Math.hypot(size, spread / 2) : size; }
}
