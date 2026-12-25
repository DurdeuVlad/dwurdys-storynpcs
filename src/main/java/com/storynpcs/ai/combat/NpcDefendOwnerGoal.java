package com.storynpcs.ai.combat;

import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.sim.SimulationScheduler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;

/**
 * Sends a hired companion against whoever is after its owner or another companion
 * of the owner, before the first blow lands. {@link WitnessProtectionManager} covers the blows themselves. Only
 * chooses the target; walking and fighting stay with the melee and ranged goals.
 */
public class NpcDefendOwnerGoal extends Goal {

    private static final int SCAN_INTERVAL_TICKS = 10;
    private static final int THREAT = 100;

    private final StoryNpcEntity npc;
    private long nextScanTick;

    public NpcDefendOwnerGoal(StoryNpcEntity npc) {
        this.npc = npc;
    }

    @Override
    public boolean canUse() {
        long now = npc.level().getGameTime();
        if (now < nextScanTick || !npc.isHired() || npc.getThreatManager().getCurrentTarget().isPresent()) {
            return false;
        }
        int sensing = npc.simulationCapabilityPeriod(SimulationScheduler.Capability.SENSING);
        nextScanTick = now + Math.max(SCAN_INTERVAL_TICKS, sensing);
        if (sensing < 0 || !(npc.level().getPlayerByUUID(npc.getFollowerRole().getOwnerUuid())
                instanceof ServerPlayer owner) || !WitnessProtectionManager.standsReadyFor(npc, owner)) {
            return false;
        }
        double radius = npc.getDefinition().map(d -> d.getAi().getAllyDefenseRadius()).orElse(0);
        npc.level().getEntitiesOfClass(LivingEntity.class, owner.getBoundingBox().inflate(radius),
                        foe -> foe.isAlive() && WitnessProtectionManager.threatensSideOf(foe, owner)
                                && WitnessProtectionManager.mayBeFought(owner, foe))
                .stream().min(java.util.Comparator.comparingDouble(npc::distanceToSqr))
                .ifPresent(foe -> npc.getThreatManager().addThreat(foe.getUUID(), THREAT));
        return false; // only picks a target, the threat table keeps the fight going
    }
}
