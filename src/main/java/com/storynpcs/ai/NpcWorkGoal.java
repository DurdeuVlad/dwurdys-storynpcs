package com.storynpcs.ai;

import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.runtime.job.NpcWorker;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/** Builders and farmers go to their work and do it by hand, see {@link NpcWorker}. */
public class NpcWorkGoal extends Goal {

    /** Ticks between two looks for work while there is none. */
    private static final int LOOK_PERIOD = 10;

    private final StoryNpcEntity npc;
    private long nextLookAt;

    public NpcWorkGoal(StoryNpcEntity npc) {
        this.npc = npc;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private boolean hasWork() {
        NpcWorker worker = npc.getWorker();
        return worker != null && !npc.getErrand().isPending() && worker.wantsToMove(npc.level().getGameTime());
    }

    @Override
    public boolean canUse() {
        long now = npc.level().getGameTime();
        if (now < nextLookAt) {
            return false;
        }
        nextLookAt = now + LOOK_PERIOD;
        return hasWork();
    }

    @Override
    public boolean canContinueToUse() {
        return hasWork();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        npc.getWorker().begin();
    }

    @Override
    public void tick() {
        NpcWorker worker = npc.getWorker();
        if (worker != null) {
            worker.tick(npc.level().getGameTime());
        }
    }

    @Override
    public void stop() {
        NpcWorker worker = npc.getWorker();
        if (worker != null) {
            worker.pause();
        } else {
            npc.getNavigation().stop();
        }
    }
}
