package com.storynpcs.block;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * The space that a block has to do with, such as the wall of a border, for
 * drawing it to the author. Measured from the corner of the block.
 *
 * @param round whether the space is a ball that fits the box
 */
public record BlockOutline(boolean round, AABB box) {

    private static final String KEY = "Outline";

    static BlockOutline box(int x, int y, int z, int width, int height, int length) {
        return new BlockOutline(false, new AABB(x, y, z, x + width, y + height, z + length));
    }

    /** Around the middle of the block's floor, where the feet of a player are. */
    static BlockOutline ball(int radius) {
        return new BlockOutline(true, AABB.ofSize(new net.minecraft.world.phys.Vec3(0.5, 0, 0.5),
                2 * radius, 2 * radius, 2 * radius));
    }

    void write(CompoundTag tag) {
        CompoundTag outline = new CompoundTag();
        outline.putBoolean("round", round);
        outline.putDouble("x0", box.minX);
        outline.putDouble("y0", box.minY);
        outline.putDouble("z0", box.minZ);
        outline.putDouble("x1", box.maxX);
        outline.putDouble("y1", box.maxY);
        outline.putDouble("z1", box.maxZ);
        tag.put(KEY, outline);
    }

    @Nullable
    static BlockOutline read(CompoundTag tag) {
        if (!tag.contains(KEY)) return null;
        CompoundTag outline = tag.getCompoundOrEmpty(KEY);
        return new BlockOutline(outline.getBooleanOr("round", false), new AABB(
                outline.getDoubleOr("x0", 0.0), outline.getDoubleOr("y0", 0.0), outline.getDoubleOr("z0", 0.0),
                outline.getDoubleOr("x1", 0.0), outline.getDoubleOr("y1", 0.0), outline.getDoubleOr("z1", 0.0)));
    }
}
