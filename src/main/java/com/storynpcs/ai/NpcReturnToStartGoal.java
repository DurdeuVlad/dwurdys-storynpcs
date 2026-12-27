package com.storynpcs.ai;

import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Brings an NPC back: one that wanders when it left its range, one that stands to the spot
 * where a fight began or a player pushed it away, and a hired one to the place it was told to hold.
 */
public class NpcReturnToStartGoal extends Goal {

    /** So many ways that end somewhere else, then it appears at its post. */
    private static final int MAX_WAYS = 4;

    /** A path may end this far from the place it leads to, see StoryNpcPathNavigator.hasLedTo. */
    private static final double LAST_STEPS = 3;
    private static final int MAX_LAST_TICKS = 40;

    private final StoryNpcEntity npc;
    private final double speedModifier;
    private int repathDelay = 0;
    private int ways = 0;
    private int lastTicks = 0;
    private boolean toFightPost = false;

    public NpcReturnToStartGoal(StoryNpcEntity npc, double speedModifier) {
        this.npc = npc;
        this.speedModifier = speedModifier;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (repathDelay > 0) {
            repathDelay--;
            return false;
        }
        toFightPost = false;
        if (!npc.isAlive()) return false;
        // P4-1: pathing-disabled tiers never start a return path.
        if (npc.simulationCapabilityPeriod(
                com.storynpcs.sim.SimulationScheduler.Capability.PATHING) < 0) {
            return false;
        }
        if (npc.isHired()) {
            // In service, "home" is the spot the owner ordered them to hold.
            BlockPos post = npc.holdPost();
            return post != null
                    && npc.distanceToSqr(post.getX() + 0.5, post.getY(), post.getZ() + 0.5) > 9.0;
        }
        var defOpt = npc.getDefinition();
        if (defOpt.isEmpty()) return false;

        NpcAi ai = defOpt.get().getAi();
        if (ai == null || !ai.isReturnToStart() || ai.getMovementType() == NpcAi.MovementType.PATHING) {
            return false;
        }
        if (ai.getMovementType() == NpcAi.MovementType.STANDING) {
            // While somebody is still its enemy the fight is not over, even out of reach.
            toFightPost = npc.fightPost() != null && npc.getThreatManager().getCurrentTarget().isEmpty();
            return toFightPost;
        }

        BlockPos start = npc.getStartPosition();
        if (start == null) return false;

        double distSq = npc.distanceToSqr(start.getX(), start.getY(), start.getZ());
        double maxDistSq = (double) ai.getWalkingRange() * (double) ai.getWalkingRange();

        return distSq > maxDistSq;
    }

    private BlockPos anchor() {
        if (toFightPost) {
            Vec3 post = npc.fightPost();
            return post == null ? null : BlockPos.containing(post);
        }
        return npc.isHired() ? npc.holdPost() : npc.getStartPosition();
    }

    @Override
    public boolean canContinueToUse() {
        // A dormant-transition mid-return ends the goal — dormant NPCs stand
        // still instead of completing the walk home.
        if (npc.simulationCapabilityPeriod(
                com.storynpcs.sim.SimulationScheduler.Capability.PATHING) < 0) {
            return false;
        }
        BlockPos start = anchor();
        if (start == null) return false;
        if (toFightPost) {
            return !isAtFightPost() && (!npc.getNavigation().isDone() || isOnLastSteps());
        }
        return !npc.getNavigation().isDone() && npc.distanceToSqr(start.getX(), start.getY(), start.getZ()) > 4.0;
    }

    private boolean isOnLastSteps() {
        Vec3 post = npc.fightPost();
        return post != null && lastTicks < MAX_LAST_TICKS && npc.position().distanceToSqr(post) < LAST_STEPS * LAST_STEPS;
    }

    private boolean isAtFightPost() {
        Vec3 post = npc.fightPost();
        return post != null && npc.position().distanceToSqr(post) < 0.8;
    }

    @Override
    public void start() {
        lastTicks = 0;
        BlockPos start = anchor();
        if (start != null) {
            npc.getNavigation().moveTo(start.getX() + 0.5, start.getY(), start.getZ() + 0.5, speedModifier);
        }
    }

    @Override
    public boolean requiresUpdateEveryTick() { return toFightPost; }

    @Override
    public void tick() {
        if (npc.getNavigation().isDone()) {
            if (toFightPost && isOnLastSteps()) {
                lastTicks++;
                Vec3 post = npc.fightPost();
                npc.getMoveControl().setWantedPosition(post.x, post.y, post.z, speedModifier);
            }
            this.repathDelay = 40;
        }
    }

    @Override
    public void stop() {
        this.repathDelay = 40;
        npc.getNavigation().stop();
        if (toFightPost) {
            endWayToFightPost();
        }
    }

    private void endWayToFightPost() {
        if (isAtFightPost()) {
            ways = 0;
            npc.takeFightPost();
        } else if (npc.getThreatManager().getCurrentTarget().isPresent()) {
            ways = 0; // a new fight on the way home
        } else if (++ways >= MAX_WAYS) {
            ways = 0;
            Vec3 post = npc.fightPost();
            if (post != null) {
                npc.teleportTo(post.x, post.y, post.z);
                npc.takeFightPost();
            }
        }
    }
}
