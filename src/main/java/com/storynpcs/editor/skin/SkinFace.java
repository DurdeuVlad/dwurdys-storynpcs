package com.storynpcs.editor.skin;

/**
 * One side of one box of the player model, in the space the game models it in:
 * 16 units are a block, y points down, the NPC looks towards negative z and its
 * right hand is at negative x.
 *
 * <p>The origin is the corner that shows the top left pixel; {@code across} and
 * {@code down} lead from there over the whole side.
 *
 * @param u left edge in a 64x64 skin
 * @param v top edge in a 64x64 skin
 */
public record SkinFace(SkinPart part, boolean clothes, Side side, int u, int v, int columns, int rows,
                       float x, float y, float z,
                       float acrossX, float acrossZ, float downY, float downZ) {

    public enum Side {
        FRONT, BACK, RIGHT, LEFT, TOP, BOTTOM;

        Side mirrored() {
            return this == RIGHT ? LEFT : this == LEFT ? RIGHT : this;
        }
    }

    /** Where a line meets this side: distance along the line, and the place on the side from 0 to 1. */
    public record Meeting(float distance, float across, float down) {}

    /** @return null when the line passes by */
    public Meeting meet(float ox, float oy, float oz, float dx, float dy, float dz) {
        // across = (ax, 0, az) and down = (0, by, bz); their cross product is the normal.
        float nx = -acrossZ * downY;
        float ny = -acrossX * downZ;
        float nz = acrossX * downY;
        float slope = nx * dx + ny * dy + nz * dz;
        if (Math.abs(slope) < 1.0e-6f) return null;
        float distance = (nx * (x - ox) + ny * (y - oy) + nz * (z - oz)) / slope;
        float px = ox + dx * distance - x;
        float py = oy + dy * distance - y;
        float pz = oz + dz * distance - z;
        float across = (px * acrossX + pz * acrossZ) / (acrossX * acrossX + acrossZ * acrossZ);
        float down = (py * downY + pz * downZ) / (downY * downY + downZ * downZ);
        if (across < 0 || across >= 1 || down < 0 || down >= 1) return null;
        return new Meeting(distance, across, down);
    }
}
