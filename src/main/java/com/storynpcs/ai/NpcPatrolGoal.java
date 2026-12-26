package com.storynpcs.ai;

import com.storynpcs.ai.pathing.StoryNpcPathNavigator;
import com.storynpcs.domain.ai.Waypoint;
import com.storynpcs.domain.ai.WaypointPath;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

public class NpcPatrolGoal extends Goal {

    /** Paths in a row that brought the NPC no nearer to its point, after which it gives the point up. */
    private static final int MAX_VAIN_PATHS = 3;

    private final StoryNpcEntity npc;
    private final double speedModifier;
    private int currentWaypointIndex = 0;
    private boolean movingForward = true;
    /** Game time until which the NPC stays at the point it has reached. */
    private long waitUntil;
    /** Game time from which the next path may be asked for. */
    private long pathAt;
    /** Whether the walk to the current point has begun. */
    private boolean onWay;
    private double nearest = Double.MAX_VALUE;
    private int vainPaths;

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
        this.waitUntil = 0;
        setOut();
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
        long now = npc.level().getGameTime();
        if (now < waitUntil) {
            return;
        }

        WaypointPath path = path();
        if (path == null || path.size() == 0) return;

        Waypoint current = path.getWaypoint(currentWaypointIndex);
        if (current == null) {
            // Points were taken away or replaced while the NPC was on its way.
            this.currentWaypointIndex = 0;
            this.movingForward = true;
            setOut();
            return;
        }

        if (!onWay) {
            if (now >= pathAt) {
                moveToCurrentWaypoint(); // the wait is over, or the queue of path requests was full
            }
        } else if (hasReached(current)) {
            this.waitUntil = now + current.waitTicks();
            goOn(path);
            if (current.waitTicks() <= 0) {
                moveToCurrentWaypoint();
            }
        } else if (npc.getNavigation().isDone() && now >= pathAt) {
            // One path reaches about as far as the NPC sees; long ways take several.
            double left = Math.sqrt(npc.distanceToSqr(current.x(), current.y(), current.z()));
            if (left < nearest - 1) {
                this.nearest = left;
                this.vainPaths = 0;
            } else if (++vainPaths >= MAX_VAIN_PATHS) {
                // Built over or fenced in. The other points are still worth a visit.
                goOn(path);
            }
            moveToCurrentWaypoint();
        }
    }

    /**
     * Whether the NPC is at the point, or as near as its path leads. A path may end
     * a block early and counts as walked within another block or so, more for a giant.
     */
    private boolean hasReached(Waypoint point) {
        return npc.distanceToSqr(point.x(), point.y(), point.z()) <= 2.25 // within 1.5 blocks
                || npc.getNavigation() instanceof StoryNpcPathNavigator navigator
                        && navigator.hasLedTo(point.x(), point.z());
    }

    /** Picks the next point. At the last point of a path that is walked once, that is the same one. */
    private void goOn(WaypointPath path) {
        int before = currentWaypointIndex;
        int[] next = path.computeNextIndex(currentWaypointIndex, movingForward);
        this.currentWaypointIndex = next[0];
        this.movingForward = (next[1] == 1);
        if (currentWaypointIndex != before) {
            setOut();
        }
    }

    private void setOut() {
        this.onWay = false;
        this.pathAt = 0;
        this.nearest = Double.MAX_VALUE;
        this.vainPaths = 0;
    }

    private WaypointPath path() {
        return npc.getDefinition().map(definition -> definition.getAi().getWaypointPath()).orElse(null);
    }

    private void moveToCurrentWaypoint() {
        WaypointPath path = path();
        Waypoint target = path == null ? null : path.getWaypoint(currentWaypointIndex);
        if (target == null) {
            return;
        }
        // At most one path per second, or per pathing period of the tier if that is longer.
        this.pathAt = npc.level().getGameTime() + Math.max(20, npc.simulationCapabilityPeriod(
                com.storynpcs.sim.SimulationScheduler.Capability.PATHING));
        // A full queue of path requests is no reason to skip the point.
        this.onWay = npc.getNavigation().moveTo(target.x(), target.y(), target.z(), speedModifier);
    }
}
