package com.storynpcs.runtime.worldevent;

import com.storynpcs.domain.worldevent.EventPoint;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Finds places to stand for those who come with an event. Never loads or generates a chunk. */
final class EventGround {

    private static final int DOWN = 8;
    private static final int UP = 6;
    private static final int TRIES = 10;

    private EventGround() {}

    static boolean isLoaded(ServerLevel level, EventPoint at) {
        return level.isPositionEntityTicking(BlockPos.containing(at.x(), at.y(), at.z()));
    }

    static Vec3 vec(EventPoint at) { return new Vec3(at.x(), at.y(), at.z()); }

    static EventPoint point(Vec3 at) { return new EventPoint(at.x, at.y, at.z); }

    /**
     * Somewhere between two distances around a spot.
     *
     * @param who null when only the ground counts
     * @return null when there is no room
     */
    static @Nullable Vec3 around(ServerLevel level, EventPoint middle, double from, double to, @Nullable Entity who) {
        for (int i = 0; i < TRIES; i++) {
            double angle = level.random.nextDouble() * Math.PI * 2;
            double distance = from + level.random.nextDouble() * (to - from);
            Vec3 found = at(level, middle.x() + Math.cos(angle) * distance, middle.y(),
                    middle.z() + Math.sin(angle) * distance, who);
            if (found != null) return found;
        }
        return null;
    }

    /** The floor close to that height, as in a cave or a house, or else the surface. */
    static @Nullable Vec3 at(ServerLevel level, double x, double y, double z, @Nullable Entity who) {
        BlockPos column = BlockPos.containing(x, y, z);
        if (!level.isPositionEntityTicking(column) || !level.getWorldBorder().isWithinBounds(column)) return null;
        for (int step = 0; step <= DOWN; step++) {
            if (fits(level, column.below(step), who)) return Vec3.atBottomCenterOf(column.below(step));
            if (step <= UP && fits(level, column.above(step), who)) return Vec3.atBottomCenterOf(column.above(step));
        }
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
        return fits(level, top, who) ? Vec3.atBottomCenterOf(top) : null;
    }

    private static boolean fits(ServerLevel level, BlockPos pos, @Nullable Entity who) {
        if (!level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                || !level.getFluidState(pos).isEmpty()) return false;
        if (who == null) {
            return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                    && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty();
        }
        return level.noCollision(who, who.getDimensions(who.getPose())
                .makeBoundingBox(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5));
    }
}
