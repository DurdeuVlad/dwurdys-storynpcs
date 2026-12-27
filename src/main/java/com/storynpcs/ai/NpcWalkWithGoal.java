package com.storynpcs.ai;

import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/** Walks with the player who escorts it, close enough to be protected and with room to fight. */
public final class NpcWalkWithGoal extends Goal {

    private static final double CLOSE = 3.5;
    private static final double BEHIND = 8.0;
    private static final int PATH_PERIOD_TICKS = 10;

    private final StoryNpcEntity npc;
    private ServerPlayer leader;
    private int nextPath;

    public NpcWalkWithGoal(StoryNpcEntity npc) {
        this.npc = npc;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        leader = npc.getQuestPart() == null ? null : npc.getQuestPart().leader();
        return leader != null && leader.level() == npc.level();
    }

    @Override
    public void start() { nextPath = 0; }

    @Override
    public void stop() {
        leader = null;
        npc.getNavigation().stop();
    }

    @Override
    public void tick() {
        npc.getLookControl().setLookAt(leader);
        double distance = npc.distanceTo(leader);
        if (distance <= CLOSE) {
            npc.getNavigation().stop();
        } else if (npc.tickCount >= nextPath) {
            nextPath = npc.tickCount + PATH_PERIOD_TICKS;
            npc.getNavigation().moveTo(leader, distance > BEHIND ? 1.35 : 1.0);
        }
    }
}
