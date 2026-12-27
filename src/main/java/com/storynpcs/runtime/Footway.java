package com.storynpcs.runtime;

import com.storynpcs.StoryNpcs;
import com.storynpcs.ai.pathing.StoryNpcPathNavigator;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.pathfinder.Path;
import org.jetbrains.annotations.Nullable;

/** Ways that a creature can go by itself, so that nobody who has to be beaten waits on a roof. */
public final class Footway {

    /** Close enough to strike, or to be struck. */
    private static final int REACH = 2;
    /** The ways that are asked for here are short, but some creatures see only a few blocks. */
    private static final float SIGHT = 48;
    private static final ResourceLocation LONG_WAY = ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "long_way");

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
        mob.moveTo(place.getX() + 0.5, place.getY(), place.getZ() + 0.5);
        mob.setOnGround(true); // or it would not look for a way at all
    }

    /**
     * Creatures look for a way only as far as they see. Whoever is told here that there is one must find it later
     * too, or it stands still in a room that has a door. So NPCs keep looking as far as this did, and so does a
     * creature of the game when the way is longer than it sees.
     */
    private static @Nullable Path find(Mob mob, BlockPos to) {
        if (mob.getNavigation() instanceof StoryNpcPathNavigator navigator) {
            navigator.lookAsFarAs(SIGHT);
            return navigator.createPath(to, REACH);
        }
        var sight = mob.getAttribute(Attributes.FOLLOW_RANGE);
        double own = sight == null ? SIGHT : sight.getValue();
        if (own >= SIGHT) return mob.getNavigation().createPath(to, REACH);
        sight.addOrUpdateTransientModifier(new AttributeModifier(LONG_WAY, SIGHT - own, AttributeModifier.Operation.ADD_VALUE));
        Path path = mob.getNavigation().createPath(to, REACH);
        if (path == null || path.getEndNode() == null || path.getEndNode().walkedDistance < own) sight.removeModifier(LONG_WAY);
        return path;
    }
}
