package com.storynpcs.domain.quest;

/**
 * A place that a player is led to.
 *
 * @param dimension the id of the dimension it is in
 * @param radius    how close counts as being there, in blocks
 */
public record GuideSpot(String dimension, double x, double y, double z, double radius) {

    public static final double NPC_RADIUS = 3.0;

    public GuideSpot {
        if (dimension == null || dimension.isBlank()) dimension = "minecraft:overworld";
    }

    public static GuideSpot npc(String dimension, double x, double y, double z) {
        return new GuideSpot(dimension, x, y, z, NPC_RADIUS);
    }

    public boolean isIn(String otherDimension) {
        return dimension.equals(otherDimension);
    }

    public double distanceTo(double px, double py, double pz) {
        return Math.sqrt((x - px) * (x - px) + (y - py) * (y - py) + (z - pz) * (z - pz));
    }

    public boolean isReached(double px, double py, double pz) {
        return distanceTo(px, py, pz) <= radius;
    }

    /**
     * How far to turn to face it, in degrees: 0 is straight ahead, 90 to the right, -90 to the left.
     *
     * @param yaw where the player looks, as the game counts it (0 is south, 90 is west)
     */
    public float turnFrom(double px, double pz, float yaw) {
        double bearing = Math.toDegrees(Math.atan2(-(x - px), z - pz));
        double turn = (bearing - yaw) % 360.0;
        if (turn >= 180.0) turn -= 360.0;
        if (turn < -180.0) turn += 360.0;
        return (float) turn;
    }

    /** 1 when it is mostly overhead, -1 when it is mostly underfoot, 0 when walking brings the player closer. */
    public int overhead(double px, double py, double pz) {
        double up = y - py;
        double across = Math.hypot(x - px, z - pz);
        return Math.abs(up) < 5.0 || Math.abs(up) < across ? 0 : up > 0 ? 1 : -1;
    }

    /** The same place in whole blocks, so that an NPC shifting its feet is no news. */
    public GuideSpot rounded() {
        return new GuideSpot(dimension, Math.floor(x) + 0.5, Math.floor(y), Math.floor(z) + 0.5, radius);
    }
}
