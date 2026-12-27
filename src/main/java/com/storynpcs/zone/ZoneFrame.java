package com.storynpcs.zone;

import com.storynpcs.domain.schematic.BuildPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.phys.Vec3;

/**
 * Where a zone lies in the world, and how it is turned.
 *
 * @param corner the corner with the lowest coordinates, after turning
 * @param turns  quarter turns clockwise, 0 to 3
 * @param width  blocks from west to east in the file, before turning
 * @param length blocks from north to south in the file, before turning
 */
public record ZoneFrame(BlockPos corner, int turns, int width, int height, int length) implements ZoneTexts.Move {

    public ZoneFrame {
        turns = Math.floorMod(turns, 4);
    }

    /** The frame that puts {@code arrival} of the zone on the block where {@code feet} are. */
    static ZoneFrame arrivingAt(BlockPos feet, int turns, ZoneManifest.Spot arrival, int width, int height, int length) {
        ZoneFrame atZero = new ZoneFrame(BlockPos.ZERO, turns, width, height, length);
        BlockPos there = atZero.block((int) Math.floor(arrival.x()), (int) Math.floor(arrival.y()),
                (int) Math.floor(arrival.z()));
        return new ZoneFrame(feet.subtract(there), turns, width, height, length);
    }

    ZoneFrame withFloor(int y) {
        return new ZoneFrame(new BlockPos(corner.getX(), y, corner.getZ()), turns, width, height, length);
    }

    /**
     * Its ground is level with the land. In a flat world the land is only four blocks thick: there a deeper
     * zone stands higher, on a low hill, and the bedrock stays.
     */
    ZoneFrame onGround(LevelHeightAccessor level, int land, int ground) {
        return withFloor(Math.max(land - ground, level.getMinBuildHeight() + 1));
    }

    public int sizeX() { return turns % 2 == 0 ? width : length; }

    public int sizeZ() { return turns % 2 == 0 ? length : width; }

    public BlockPos end() { return corner.offset(sizeX() - 1, height - 1, sizeZ() - 1); }

    public boolean contains(int x, int z) {
        return x >= corner.getX() && z >= corner.getZ() && x < corner.getX() + sizeX() && z < corner.getZ() + sizeZ();
    }

    /** How far a column lies outside, in blocks as the crow flies; 0 inside. */
    public double distanceOutside(int x, int z) {
        int dx = Math.max(Math.max(corner.getX() - x, x - corner.getX() - sizeX() + 1), 0);
        int dz = Math.max(Math.max(corner.getZ() - z, z - corner.getZ() - sizeZ() + 1), 0);
        return Math.hypot(dx, dz);
    }

    public boolean overlaps(ZoneFrame other) {
        BlockPos a = end(), b = other.end();
        return corner.getX() <= b.getX() && other.corner.getX() <= a.getX()
                && corner.getZ() <= b.getZ() && other.corner.getZ() <= a.getZ()
                && corner.getY() <= b.getY() && other.corner.getY() <= a.getY();
    }

    /** The place in the world of a block of the zone. */
    public BlockPos block(int x, int y, int z) {
        int[] turned = BuildPlan.rotateOffset(x, z, width, length, turns);
        return corner.offset(turned[0], y, turned[1]);
    }

    /** The place in the world of any point of the zone, not only of whole blocks. */
    @Override
    public Vec3 point(double x, double y, double z) {
        double tx = switch (turns) { case 1 -> length - z; case 2 -> width - x; case 3 -> z; default -> x; };
        double tz = switch (turns) { case 1 -> x; case 2 -> length - z; case 3 -> width - x; default -> z; };
        return new Vec3(corner.getX() + tx, corner.getY() + y, corner.getZ() + tz);
    }

    @Override
    public float yaw(float yaw) {
        return net.minecraft.util.Mth.wrapDegrees(yaw + 90.0F * turns);
    }
}
