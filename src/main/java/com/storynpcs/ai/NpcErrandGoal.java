package com.storynpcs.ai;

import com.storynpcs.ai.pathing.StoryNpcPathNavigator;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.sim.SimulationScheduler;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Somebody has sent the NPC somewhere, for example a script with {@code walkTo},
 * see {@link com.storynpcs.script.api.ScriptHostApi}. A fight and a talk come
 * first, then the NPC goes on. Its own work, patrol and strolls wait until it
 * has arrived.
 */
public class NpcErrandGoal extends Goal {

    /** Farther than this is no walk but a mistake. */
    public static final double MAX_DISTANCE = 512;
    private static final double ARRIVED = 0.5;
    /** How close the NPC comes to a player it walks to. */
    private static final double BESIDE_PLAYER = 2.5;
    /** Paths may end up to two blocks early, so the last step is made without one. */
    private static final double LAST_STEP = 2.5;
    private static final int LAST_STEP_TICKS = 40;
    /** Paths in a row that bring the NPC no nearer before it gives up. */
    private static final int MAX_VAIN_PATHS = 3;
    private static final int REPATH_PAUSE = 10;
    /** Ten minutes of walking. */
    private static final int MAX_TICKS = 12_000;

    /**
     * @param key      the same order again under the same key does not start the walk anew
     * @param spot     where to, or {@code null} if the NPC walks to {@code player}
     * @param whenDone hears whether the NPC got there; not called if the errand is replaced or called off
     */
    public record Errand(String key, @Nullable Vec3 spot, @Nullable UUID player, double speed,
                         Consumer<Boolean> whenDone) {
        private boolean isSameWalk(@Nullable Errand other) {
            return other != null && key.equals(other.key) && speed == other.speed
                    && Objects.equals(spot, other.spot) && Objects.equals(player, other.player);
        }
    }

    private final StoryNpcEntity npc;
    private Errand errand;
    private long orderedAt;

    private int ticks;
    private int vainPaths;
    private int lastStep;
    private long pathAt;
    private boolean onPath;
    private Vec3 pathGoal = Vec3.ZERO;
    private double nearest;

    public NpcErrandGoal(StoryNpcEntity npc) {
        this.npc = npc;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    public void send(Errand order) {
        if (order.isSameWalk(errand)) {
            return;
        }
        errand = order;
        orderedAt = npc.level().getGameTime();
        ticks = 0;
        restart();
    }

    /** Ends the walk without telling whoever ordered it. */
    public boolean forget() {
        boolean had = errand != null;
        errand = null;
        return had;
    }

    public boolean isPending() {
        return errand != null;
    }

    /** Whether somebody sent the NPC off at that time or later. */
    boolean isOrderedSince(long time) {
        return errand != null && orderedAt >= time;
    }

    private void restart() {
        onPath = false;
        pathAt = 0;
        lastStep = 0;
        vainPaths = 0;
        nearest = Double.MAX_VALUE;
    }

    @Override
    public boolean canUse() {
        if (errand == null) {
            return false;
        }
        if (npc.isHired() || goal() == null) {
            end(false);
            return false;
        }
        return !npc.isPassenger() && npc.getThreatManager().getCurrentTarget().isEmpty()
                && npc.simulationCapabilityPeriod(SimulationScheduler.Capability.PATHING) >= 0;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        npc.getNavigation().stop();
        lookFar(true);
        restart();
    }

    private void lookFar(boolean far) {
        if (npc.getNavigation() instanceof StoryNpcPathNavigator navigator) navigator.setOnErrand(far);
    }

    @Override
    public void stop() {
        npc.getNavigation().stop();
        lookFar(false);
    }

    @Nullable
    private Vec3 goal() {
        if (errand.spot() != null) {
            return errand.spot();
        }
        Player player = npc.level().getPlayerByUUID(errand.player());
        return player == null || !player.isAlive() || player.isSpectator()
                || player.distanceToSqr(npc) > MAX_DISTANCE * MAX_DISTANCE ? null : player.position();
    }

    @Override
    public void tick() {
        Vec3 to = errand == null ? null : goal();
        if (to == null) {
            return; // canContinueToUse ends it
        }
        long now = npc.level().getGameTime();
        boolean toPlayer = errand.player() != null;
        double dx = to.x - npc.getX();
        double dz = to.z - npc.getZ();
        double flat = Math.sqrt(dx * dx + dz * dz);
        boolean level = Math.abs(to.y - npc.getY()) < 1.5;
        double near = toPlayer ? BESIDE_PLAYER + (npc.getBbWidth() - 0.6) / 2 : ARRIVED;
        if (level && flat <= near) {
            end(true);
            return;
        }
        if (++ticks > MAX_TICKS) {
            end(false);
            return;
        }
        if (toPlayer && pathGoal.distanceToSqr(to) > 4 && now >= pathAt) {
            onPath = false; // the player has moved on
            vainPaths = 0;
            nearest = Double.MAX_VALUE;
        }
        if (onPath && !npc.getNavigation().isDone()) {
            return;
        }
        if (onPath && !toPlayer && level && flat <= LAST_STEP) {
            npc.getMoveControl().setWantedPosition(to.x, to.y, to.z, errand.speed());
            if (++lastStep > LAST_STEP_TICKS) {
                end(flat <= ARRIVED + npc.getBbWidth()); // somebody stands there
            }
            return;
        }
        if (onPath) {
            // One path reaches about as far as the NPC sees; long ways take several.
            onPath = false;
            double left = npc.position().distanceTo(to);
            if (left < nearest - 1) {
                nearest = left;
                vainPaths = 0;
            } else if (++vainPaths >= MAX_VAIN_PATHS) {
                end(false);
                return;
            }
        }
        if (now >= pathAt) {
            pathAt = now + REPATH_PAUSE;
            pathGoal = to;
            lastStep = 0;
            // A full queue of path requests is no reason to give up.
            onPath = npc.getNavigation().moveTo(to.x, to.y, to.z, errand.speed());
        }
    }

    private void end(boolean arrived) {
        Errand ended = errand;
        errand = null;
        npc.getNavigation().stop();
        ended.whenDone().accept(arrived); // may send the NPC on at once
    }
}
