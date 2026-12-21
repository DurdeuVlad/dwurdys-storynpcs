package com.storynpcs.ai;

import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

public class NpcReturnToStartGoal extends Goal {

    private final StoryNpcEntity npc;
    private final double speedModifier;
    private int repathDelay = 0;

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
        if (ai == null || !ai.isReturnToStart() || ai.getMovementType() != NpcAi.MovementType.WANDERING) {
            return false;
        }

        BlockPos start = npc.getStartPosition();
        if (start == null) return false;

        double distSq = npc.distanceToSqr(start.getX(), start.getY(), start.getZ());
        double maxDistSq = (double) ai.getWalkingRange() * (double) ai.getWalkingRange();

        return distSq > maxDistSq;
    }

    private BlockPos anchor() {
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
        return !npc.getNavigation().isDone() && npc.distanceToSqr(start.getX(), start.getY(), start.getZ()) > 4.0;
    }

    @Override
    public void start() {
        BlockPos start = anchor();
        if (start != null) {
            npc.getNavigation().moveTo(start.getX() + 0.5, start.getY(), start.getZ() + 0.5, speedModifier);
        }
    }

    @Override
    public void tick() {
        if (npc.getNavigation().isDone()) {
            this.repathDelay = 40;
        }
    }

    @Override
    public void stop() {
        this.repathDelay = 40;
        npc.getNavigation().stop();
    }
}