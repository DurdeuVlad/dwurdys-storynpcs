package com.storynpcs.ai;

import com.storynpcs.domain.ai.Waypoint;
import com.storynpcs.domain.ai.WaypointPath;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

public class NpcPatrolGoal extends Goal {

    private final StoryNpcEntity npc;
    private final double speedModifier;
    private int currentWaypointIndex = 0;
    private boolean movingForward = true;
    private int waitTicksRemaining = 0;
    private int repathDelay = 0;

    public NpcPatrolGoal(StoryNpcEntity npc, double speedModifier) {
        this.npc = npc;
        this.speedModifier = speedModifier;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    public int getCurrentWaypointIndex() {
        return currentWaypointIndex;
    }

    public void setCurrentWaypointIndex(int currentWaypointIndex) {
        this.currentWaypointIndex = currentWaypointIndex;
    }

    public boolean isMovingForward() {
        return movingForward;
    }

    @Override
    public boolean canUse() {
        if (!npc.isAlive() || npc.isHired()) return false;
        // P4-1: a tier whose pathing budget is disabled patrols never — the
        // dormant NPC stands its post instead of spending path finds.
        if (npc.simulationCapabilityPeriod(
                com.storynpcs.sim.SimulationScheduler.Capability.PATHING) < 0) {
            return false;
        }
        var defOpt = npc.getDefinition();
        if (defOpt.isEmpty()) return false;

        NpcAi ai = defOpt.get().getAi();
        if (ai == null || ai.getMovementType() != NpcAi.MovementType.PATHING) {
            return false;
        }

        WaypointPath path = ai.getWaypointPath();
        return path != null && path.size() > 0;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        this.waitTicksRemaining = 0;
        this.repathDelay = 0;
        moveToCurrentWaypoint();
    }

    @Override
    public void stop() {
        // Tier downgrade to a pathing-disabled tier halts the patrol outright —
        // a dormant NPC stands its post rather than finishing the in-flight leg.
        npc.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (waitTicksRemaining > 0) {
            waitTicksRemaining--;
            return;
        }

        var defOpt = npc.getDefinition();
        if (defOpt.isEmpty()) return;

        WaypointPath path = defOpt.get().getAi().getWaypointPath();
        if (path == null || path.size() == 0) return;

        Waypoint current = path.getWaypoint(currentWaypointIndex);
        if (current == null) return;

        if (hasReached(current)) {
            if (current.waitTicks() > 0 && waitTicksRemaining == 0) {
                waitTicksRemaining = current.waitTicks();
            }

            int[] next = path.computeNextIndex(currentWaypointIndex, movingForward);
            this.currentWaypointIndex = next[0];
            this.movingForward = (next[1] == 1);
            this.repathDelay = 0;

            moveToCurrentWaypoint();
        } else if (npc.getNavigation().isDone()) {
            if (--this.repathDelay <= 0) {
                // At most one repath per second, widened to the tier's
                // pathing period when the budget degrades it further.
                this.repathDelay = Math.max(20, npc.simulationCapabilityPeriod(
                        com.storynpcs.sim.SimulationScheduler.Capability.PATHING));
                moveToCurrentWaypoint();
            }
        }
    }

    /**
     * Within 1.5 blocks, or where a path to the waypoint ended: that may be one block beside it, and
     * an NPC that only counted the distance would stand there for good.
     */
    private boolean hasReached(Waypoint waypoint) {
        double distSq = npc.distanceToSqr(waypoint.x(), waypoint.y(), waypoint.z());
        if (distSq <= 2.25) return true;
        var navigation = npc.getNavigation();
        return distSq <= 9.0 && navigation.isDone()
                && navigation.getPath() != null && navigation.getPath().canReach();
    }

    private void moveToCurrentWaypoint() {
        var defOpt = npc.getDefinition();
        if (defOpt.isEmpty()) return;

        WaypointPath path = defOpt.get().getAi().getWaypointPath();
        if (path != null && path.size() > 0) {
            Waypoint target = path.getWaypoint(currentWaypointIndex);
            if (target != null) {
                npc.getNavigation().moveTo(target.x(), target.y(), target.z(), speedModifier);
            }
        }
    }
}