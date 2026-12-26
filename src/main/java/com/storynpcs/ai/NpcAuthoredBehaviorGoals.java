package com.storynpcs.ai;

import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.ai.goal.BreakDoorGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.pathfinder.Path;

/**
 * Authored-behavior goals gated on {@link NpcAi} vocabulary flags (P3-3 / B6-B7
 * parity). Each vanilla-style primitive is wrapped so the authored flag is the
 * single on/off switch — goals are always registered, never rebuilt when a
 * definition refreshes, and degrade to a no-op when the flag is off or no
 * definition resolves.
 */
public final class NpcAuthoredBehaviorGoals {

    private NpcAuthoredBehaviorGoals() {}

    private static NpcAi ai(StoryNpcEntity npc) {
        return npc.getDefinition().map(d -> d.getAi()).orElse(null);
    }

    /** B6 "watch closest": tracks the nearest player while idle. */
    public static class WatchClosestGoal extends LookAtPlayerGoal {
        private final StoryNpcEntity npc;

        public WatchClosestGoal(StoryNpcEntity npc, float radius) {
            super(npc, Player.class, radius);
            this.npc = npc;
        }

        @Override
        public boolean canUse() {
            NpcAi ai = ai(npc);
            return ai != null && ai.isWatchClosest() && super.canUse();
        }
    }

    /** B7 "panic": runs randomly when hurt instead of retaliating. */
    public static class PanicOnHurtGoal extends PanicGoal {
        private final StoryNpcEntity npc;

        public PanicOnHurtGoal(StoryNpcEntity npc, double speedModifier) {
            super(npc, speedModifier);
            this.npc = npc;
        }

        @Override
        public boolean canUse() {
            NpcAi ai = ai(npc);
            return ai != null && ai.isPanicOnHurt() && super.canUse();
        }
    }

    /** B6 "door bust": breaks closed doors instead of opening them. */
    public static class DoorBustGoal extends BreakDoorGoal {
        private final StoryNpcEntity npc;

        public DoorBustGoal(StoryNpcEntity npc) {
            super(npc, difficulty -> difficulty != Difficulty.PEACEFUL);
            this.npc = npc;
        }

        @Override
        public boolean canUse() {
            NpcAi ai = ai(npc);
            return ai != null && ai.isDoorBust() && super.canUse();
        }

        /** Whether the NPC breaks this door; where that is not allowed it may still use the handle. */
        static boolean breaks(StoryNpcEntity npc, BlockPos door) {
            NpcAi ai = ai(npc);
            return ai != null && ai.isDoorBust()
                    && npc.level().getDifficulty() != Difficulty.PEACEFUL
                    && npc.level() instanceof net.minecraft.server.level.ServerLevel level
                    && net.neoforged.neoforge.common.CommonHooks.canEntityDestroy(level, door, npc);
        }
    }

    /**
     * B6 "find shade": when standing under open sky in daylight, path toward
     * the nearest roofed block inside the authored walking range.
     */
    public static class SeekShadeGoal extends Goal {
        private final StoryNpcEntity npc;
        private int scanCooldown;
        private BlockPos spot;
        private int lastStepTicks;

        public SeekShadeGoal(StoryNpcEntity npc) {
            this.npc = npc;
            setFlags(java.util.EnumSet.of(Goal.Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            NpcAi ai = ai(npc);
            if (ai == null || !ai.isSeekShade()) {
                return false;
            }
            if (scanCooldown > 0) {
                scanCooldown--;
                return false;
            }
            scanCooldown = 20;
            // Seeking cover mid-combat would drag the NPC off its engagement —
            // shade seeking is an idle-only behavior.
            if (npc.getTarget() != null || npc.getThreatManager().getCurrentTarget().isPresent()) {
                return false;
            }
            if (!npc.level().isBrightOutside() || !npc.level().canSeeSky(npc.blockPosition())) {
                return false;
            }
            var shelter = findShelteredBlock(npc, ai.getWalkingRange());
            if (shelter.isEmpty()) {
                return false;
            }
            spot = shelter.get();
            return npc.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0.8D);
        }

        @Override
        public void start() {
            lastStepTicks = 0;
        }

        @Override
        public boolean canContinueToUse() {
            return !npc.getNavigation().isDone() || needsLastStep(npc, spot, lastStepTicks);
        }

        /** The nearest shade is the edge of it, so a path that ends early ends in the sun. */
        @Override
        public void tick() {
            if (npc.getNavigation().isDone()) {
                lastStepTicks++;
                lastStep(npc, spot, 0.8D);
            }
        }
    }

    /**
     * B6 "move indoors": goes into a building when it is night or raining,
     * gated on the authored flag. Where there is no building in reach, any
     * roof has to do.
     */
    public static class ShelterIndoorsGoal extends Goal {
        private final StoryNpcEntity npc;
        private int scanCooldown;
        private BlockPos spot;
        private int lastStepTicks;

        public ShelterIndoorsGoal(StoryNpcEntity npc) {
            this.npc = npc;
            setFlags(java.util.EnumSet.of(Goal.Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (!wantsShelter(npc)) {
                return false;
            }
            if (scanCooldown > 0) {
                scanCooldown--;
                return false;
            }
            scanCooldown = 20;
            if (npc.getTarget() != null || npc.getThreatManager().getCurrentTarget().isPresent()) {
                return false; // idle-only, like SeekShadeGoal
            }
            // Not all in the same tick when a whole village goes home at dusk.
            scanCooldown += npc.getRandom().nextInt(10);
            BlockPos here = npc.blockPosition();
            if (isIndoors(npc.level(), here) && !isBesideDoor(npc.level(), here)) {
                return false;
            }
            Path way = wayToShelter(npc, ai(npc).getWalkingRange());
            if (way == null) {
                scanCooldown = 100; // nowhere to go, no need to search every other second
                return false;
            }
            spot = way.getTarget();
            npc.getNavigation().stop();
            return npc.getNavigation().moveTo(way, 1.0D);
        }

        @Override
        public void start() {
            lastStepTicks = 0;
        }

        @Override
        public boolean canContinueToUse() {
            return wantsShelter(npc) && (!npc.getNavigation().isDone()
                    || needsLastStep(npc, spot, lastStepTicks));
        }

        /** A path may end more than a block early, which can be in the middle of the doorway. */
        @Override
        public void tick() {
            if (npc.getNavigation().isDone()) {
                lastStepTicks++;
                lastStep(npc, spot, 1.0D);
            }
        }
    }

    /** Whether a path to this block has ended beside it. Somebody may stand there, so this is not tried for long. */
    private static boolean needsLastStep(StoryNpcEntity npc, BlockPos spot, int triedFor) {
        return triedFor < 40 && spot.closerToCenterThan(npc.position(), 3.0) && !spot.equals(npc.blockPosition());
    }

    private static void lastStep(StoryNpcEntity npc, BlockPos spot, double speed) {
        npc.getMoveControl().setWantedPosition(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, speed);
    }

    /** Whether the NPC belongs indoors now: at night and in the rain, if it does that at all. */
    public static boolean wantsShelter(StoryNpcEntity npc) {
        NpcAi ai = ai(npc);
        return ai != null && ai.isShelterIndoors() && npc.level().dimensionType().hasSkyLight()
                && (!npc.level().isBrightOutside() || npc.level().isRaining());
    }

    /** Whether the NPC has a roof over its head and should not stroll out from under it. */
    public static boolean staysUnderRoof(StoryNpcEntity npc) {
        return wantsShelter(npc) && !npc.level().canSeeSky(npc.blockPosition());
    }

    /**
     * Nearest standable position not exposed to the sky inside the authored
     * walking range.
     */
    private static java.util.Optional<BlockPos> findShelteredBlock(StoryNpcEntity npc,
                                                                   int authoredRange) {
        return shelteredBlocks(npc, authoredRange).stream().findFirst();
    }

    /** How many of the nearest roofed blocks are looked at more closely. */
    private static final int ROOM_CANDIDATES = 256;
    /** How many positions one path search tries to reach. */
    private static final int PATH_TARGETS = 64;
    /** Farther than this, a path that ends early is still a step in the right direction. */
    private static final double NEAR = 12.0;

    /**
     * The way to the best shelter that can be reached: a free position in a
     * building; then one beside a door or taken by somebody else, where the
     * first one in would block the way for the others; then any roof.
     *
     * @return {@code null} if there is nothing better than where the NPC stands
     */
    private static Path wayToShelter(StoryNpcEntity npc, int authoredRange) {
        var level = npc.level();
        BlockPos here = npc.blockPosition();
        var roofed = shelteredBlocks(npc, authoredRange);
        var free = new java.util.LinkedHashSet<BlockPos>();
        var crowded = new java.util.LinkedHashSet<BlockPos>();
        for (BlockPos pos : roofed.subList(0, Math.min(ROOM_CANDIDATES, roofed.size()))) {
            if (free.size() >= PATH_TARGETS) {
                break;
            }
            if (isIndoors(level, pos)) {
                boolean taken = isBesideDoor(level, pos) || !level.getEntitiesOfClass(StoryNpcEntity.class,
                        new net.minecraft.world.phys.AABB(pos),
                        other -> other != npc && other.blockPosition().equals(pos)).isEmpty();
                if (!taken) {
                    free.add(pos);
                } else if (crowded.size() < PATH_TARGETS) {
                    crowded.add(pos);
                }
            }
        }
        Path way = wayTo(npc, free);
        if (way == null && !isIndoors(level, here)) {
            way = wayTo(npc, crowded);
            if (way == null && level.canSeeSky(here)) {
                way = wayTo(npc, new java.util.LinkedHashSet<>(
                        roofed.subList(0, Math.min(PATH_TARGETS, roofed.size()))));
            }
        }
        return way;
    }

    private static Path wayTo(StoryNpcEntity npc, java.util.Set<BlockPos> spots) {
        Path path = spots.isEmpty() ? null : npc.getNavigation().createPath(spots, 0);
        if (path == null || path.canReach()) {
            return path;
        }
        // Only from the open: whoever stands under a tree would leave it for a locked house and come back.
        return npc.level().canSeeSky(npc.blockPosition())
                && !path.getTarget().closerToCenterThan(npc.position(), NEAR) ? path : null;
    }

    /** Farthest a wall may be away from somebody who counts as indoors. */
    private static final int ROOM_REACH = 24;

    /** Under a roof that goes on to a wall or a door on all four sides, unlike under a tree or the eaves. */
    private static boolean isIndoors(Level level, BlockPos pos) {
        if (level.canSeeSky(pos)) {
            return false;
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            // At head height, so that neither a ditch nor a table counts as a wall.
            BlockPos.MutableBlockPos at = pos.above().mutable();
            int steps = 0;
            do {
                at.move(side);
                if (++steps > ROOM_REACH || level.canSeeSky(at)) {
                    return false;
                }
            } while (level.getBlockState(at).getCollisionShape(level, at).isEmpty());
        }
        return true;
    }

    private static boolean isBesideDoor(Level level, BlockPos pos) {
        if (level.getBlockState(pos).getBlock() instanceof DoorBlock) {
            return true;
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (level.getBlockState(pos.relative(side)).getBlock() instanceof DoorBlock) {
                return true;
            }
        }
        return false;
    }

    /**
     * Standable positions not exposed to the sky, nearest first. Bounded: the
     * scan box is at most {@code range} on each horizontal axis and three
     * blocks tall.
     */
    private static java.util.List<BlockPos> shelteredBlocks(StoryNpcEntity npc, int authoredRange) {
        int range = Math.max(1, Math.min(64, authoredRange));
        BlockPos origin = npc.blockPosition();
        var found = new java.util.ArrayList<BlockPos>();
        for (BlockPos pos : BlockPos.betweenClosed(
                origin.offset(-range, -2, -range), origin.offset(range, 2, range))) {
            if (!npc.level().canSeeSky(pos)
                    && npc.level().getBlockState(pos).isAir()
                    && npc.getNavigation().isStableDestination(pos)) {
                found.add(pos.immutable());
            }
        }
        found.sort(java.util.Comparator.comparingDouble(origin::distSqr));
        return found;
    }
}
