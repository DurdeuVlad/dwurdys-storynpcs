package com.storynpcs.domain.block;

import org.jetbrains.annotations.Nullable;

/**
 * The space that a border closes: one block thick, wider and higher as the
 * author set it. Works out where somebody ends up who runs against it.
 */
public record BorderWall(boolean alongX, double minX, double minY, double minZ,
                         double maxX, double maxY, double maxZ) {

    /** Left between the wall and whoever stands at it, so that the next look finds them outside. */
    private static final double GAP = 0.01;

    /** A position of the feet. */
    public record Spot(double x, double y, double z) {}

    /** @param alongX whether the wall runs from west to east, or from north to south */
    public static BorderWall of(int x, int y, int z, boolean alongX, int width, int height) {
        int before = (width - 1) / 2;
        return alongX
                ? new BorderWall(true, x - before, y, z, x - before + width, y + height, z + 1)
                : new BorderWall(false, x, y, z - before, x + 1, y + height, z - before + width);
    }

    /**
     * Where somebody who went from one spot to the other has to be instead.
     * They keep moving along the wall and up or down, and never end on top of
     * it, since there is nothing to stand on.
     *
     * @return null when the way does not touch the wall
     */
    @Nullable
    public Spot hold(Spot from, Spot to, double halfWidth, double bodyHeight) {
        double[] low = {minX - halfWidth, minY - bodyHeight, minZ - halfWidth};
        double[] high = {maxX + halfWidth, maxY, maxZ + halfWidth};
        double[] start = {from.x, from.y, from.z};
        double[] end = {to.x, to.y, to.z};
        double enter = -1;
        double leave = 1;
        int enterAxis = -1;
        for (int axis = 0; axis < 3; axis++) {
            double way = end[axis] - start[axis];
            if (way == 0) {
                if (start[axis] <= low[axis] || start[axis] >= high[axis]) return null;
                continue;
            }
            double in = ((way > 0 ? low[axis] : high[axis]) - start[axis]) / way;
            double out = ((way > 0 ? high[axis] : low[axis]) - start[axis]) / way;
            if (in > enter) {
                enter = in;
                enterAxis = axis;
            }
            leave = Math.min(leave, out);
        }
        if (enter >= leave || enter >= 1 || leave <= 0) return null;
        int thin = alongX ? 2 : 0;
        boolean fromOutside = enter >= 0;
        // From above or below, and for somebody who stood in the wall when it closed, the nearer side counts.
        int axis = fromOutside && enterAxis != 1 && enterAxis != -1 ? enterAxis : thin;
        boolean lowSide = start[axis] < (low[axis] + high[axis]) / 2;
        end[axis] = lowSide ? low[axis] - GAP : high[axis] + GAP;
        return new Spot(end[0], end[1], end[2]);
    }
}
