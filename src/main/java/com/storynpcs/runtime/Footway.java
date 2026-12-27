package com.storynpcs.runtime;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.Path;
import org.jetbrains.annotations.Nullable;

/** Ways that a creature can go by itself, so that nobody who has to be beaten waits on a roof. */
public final class Footway {

    /** Close enough to strike, or to be struck. */
    private static final int REACH = 2;
    /** Longer than most creatures see, which is as far as they look for a way otherwise. */
    private static final float WAY_BLOCKS = 48;

    /** Farther than across a room. */
    private static final double FIRST_STEPS = 9;

    private Footway() {}

    /** Whether a creature that is not in the world yet could go from one place to another. It is put at the first. */
    public static boolean leads(Mob mob, BlockPos from, BlockPos to) {
        put(mob, from);
        return leads(mob, to);
    }

    /** From where it is now. No answer is no way. */
    public static boolean leads(Mob mob, BlockPos to) {
        if (mob.blockPosition().closerThan(to, REACH)) return true;
        Path path = find(mob, to);
        return path != null && path.canReach();
    }

    /**
     * For a place that is too far away for a whole way: whether the creature could at least set out for it, and is
     * not shut in or on a roof. It is put where it would start.
     */
    public static boolean setsOut(Mob mob, BlockPos from, BlockPos to) {
        put(mob, from);
        Path path = find(mob, to);
        return path != null && (path.canReach()
                || path.getEndNode() != null && path.getEndNode().distanceTo(to) <= Math.sqrt(from.distSqr(to)) - FIRST_STEPS);
    }

    private static void put(Mob mob, BlockPos place) {
        mob.snapTo(place.getX() + 0.5, place.getY(), place.getZ() + 0.5);
        mob.setOnGround(true); // or it would not look for a way at all
    }

    /**
     * It also keeps looking that far when it goes by itself later: one who sees eight blocks would otherwise stay
     * behind the closed door of a tower, although the way that was found here leads through it.
     */
    private static @Nullable Path find(Mob mob, BlockPos to) {
        mob.getNavigation().setRequiredPathLength(WAY_BLOCKS);
        return mob.getNavigation().createPath(to, REACH);
    }
}
