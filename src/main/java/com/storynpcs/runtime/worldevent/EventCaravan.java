package com.storynpcs.runtime.worldevent;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.worldevent.EventStage;
import com.storynpcs.domain.worldevent.EventState;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Those who are escorted: a leader who walks the route, and the others behind. */
final class EventCaravan {

    private static final double REACHED = 2.5;
    private static final double BEHIND = 2.5;
    /** Animals are slower than people, so who falls behind hurries. */
    private static final double MOST_HURRY = 3;
    /** After so long without a step, they are put at the next point: no wall may end an event. */
    private static final int STUCK_TICKS = 300;

    private final StoryNpcs mod;
    private final NamespacedId event;
    private final List<UUID> members = new ArrayList<>();
    private Vec3 lastStep = Vec3.ZERO;
    private int still;

    EventCaravan(StoryNpcs mod, NamespacedId event) {
        this.mod = mod;
        this.event = event;
    }

    boolean isLeader(UUID entity) { return !members.isEmpty() && members.get(0).equals(entity); }

    @Nullable Mob leader(ServerLevel level) {
        return !members.isEmpty() && level.getEntity(members.get(0)) instanceof Mob mob && mob.isAlive() ? mob : null;
    }

    List<Mob> present(ServerLevel level) {
        List<Mob> there = new ArrayList<>();
        for (UUID id : members) if (level.getEntity(id) instanceof Mob mob && mob.isAlive()) there.add(mob);
        return there;
    }

    /**
     * @param mayGo whether nothing holds them up
     * @return true when the end of the route is reached
     */
    boolean tick(ServerLevel level, EventStage stage, EventState state, boolean mayGo, int ticks) {
        List<EventPoint> route = stage.getRoute();
        if (state.caravan == null) {
            state.caravan = route.get(0);
            state.progress = 1;
        }
        Mob leader = leader(level);
        if (leader == null) {
            come(level, stage, state);
            leader = leader(level);
            if (leader == null) return false;
        }
        state.caravan = EventGround.point(leader.position());
        state.caravanHealth = leader.getHealth();
        if (state.progress < route.size() && isAt(leader, route.get(state.progress))) state.progress++;
        if (state.progress >= route.size()) return true;

        double speed = stage.getSpeedPercent() / 100.0;
        if (mayGo && !EventForce.hasTarget(level, leader)) {
            Vec3 next = EventGround.vec(route.get(state.progress));
            EventForce.go(leader, next, speed);
            still = leader.position().distanceTo(lastStep) < 0.5 ? still + ticks : 0;
            if (still == 0) lastStep = leader.position();
            if (still >= STUCK_TICKS) {
                still = 0;
                leader.teleportTo(next.x, next.y, next.z);
            }
        } else {
            still = 0;
            halt(leader);
        }
        follow(level, leader, speed);
        return false;
    }

    private static boolean isAt(Mob leader, EventPoint point) {
        double x = leader.getX() - point.x(), z = leader.getZ() - point.z();
        double reach = REACHED + leader.getBbWidth() / 2;
        return x * x + z * z <= reach * reach && Math.abs(leader.getY() - point.y()) < 4;
    }

    private static void halt(Mob mob) {
        if (mob instanceof StoryNpcEntity npc) {
            npc.getErrand().forget();
            npc.setStartPosition(npc.blockPosition());
        } else {
            mob.getNavigation().stop();
        }
    }

    /** Each walks behind the one before it. */
    private void follow(ServerLevel level, Mob leader, double speed) {
        Mob before = leader;
        for (Mob mob : present(level)) {
            if (mob == leader) continue;
            double gap = BEHIND + (mob.getBbWidth() + before.getBbWidth()) / 2;
            double way = mob.distanceTo(before);
            if (way > 40) {
                mob.teleportTo(before.getX(), before.getY(), before.getZ());
            } else if (way > gap) {
                Vec3 back = mob.position().subtract(before.position()).normalize().scale(gap - 0.5);
                EventForce.go(mob, before.position().add(back.x, 0, back.z), speed * net.minecraft.util.Mth.clamp(way / gap, 1, MOST_HURRY));
            }
            before = mob;
        }
    }

    private void come(ServerLevel level, EventStage stage, EventState state) {
        if (!EventGround.isLoaded(level, state.caravan)) return;
        leave(level);
        for (NamespacedId id : stage.getCaravan()) {
            Mob mob = EventForce.create(mod, level, id);
            if (mob == null) continue;
            Vec3 place = EventGround.around(level, state.caravan, 0, members.isEmpty() ? 1 : 3, mob);
            if (place == null) place = EventGround.vec(state.caravan);
            if (!EventForce.add(level, mob, place, event)) continue;
            if (members.isEmpty() && state.caravanHealth > 0) {
                mob.setHealth(Math.min(mob.getMaxHealth(), state.caravanHealth));
            }
            members.add(mob.getUUID());
        }
    }

    void leave(ServerLevel level) {
        List<Mob> there = present(level);
        members.clear();
        there.forEach(mob -> EventForce.sendAway(mob, level));
    }
}
