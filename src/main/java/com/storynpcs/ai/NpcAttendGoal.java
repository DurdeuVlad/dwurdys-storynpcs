package com.storynpcs.ai;

import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/**
 * Somebody who is spoken to stops, turns to the player and stays until the
 * conversation or the shop is closed. A fight comes first. When a script answers
 * the click by sending the NPC somewhere, it goes as soon as no screen is open.
 */
public class NpcAttendGoal extends Goal {

    /** How long the NPC stays turned to the player after a click that opened nothing. */
    private static final int MOMENT = 60;
    /** Nobody is held up for longer than this, even by a player who left a screen open. */
    private static final int LONGEST = 2_400;
    private static final double NEAR = 8.0;

    private final StoryNpcEntity npc;
    private ServerPlayer player;
    private long since;

    public NpcAttendGoal(StoryNpcEntity npc) {
        this.npc = npc;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    /** A player has just clicked the NPC. */
    public void attendTo(ServerPlayer player) {
        this.player = player;
        this.since = npc.level().getGameTime();
    }

    @Override
    public boolean canUse() {
        if (player == null) {
            return false;
        }
        long passed = npc.level().getGameTime() - since;
        boolean attends = !player.isRemoved() && player.isAlive() && player.level() == npc.level()
                && player.closerThan(npc, NEAR) && !npc.isHired()
                && npc.getThreatManager().getCurrentTarget().isEmpty()
                && passed < (hasScreenOpen() ? LONGEST : npc.getErrand().isOrderedSince(since) ? 0 : MOMENT);
        if (!attends) {
            player = null;
        }
        return attends;
    }

    private boolean hasScreenOpen() {
        if (player.containerMenu != player.inventoryMenu) {
            return true;
        }
        var mod = StoryNpcsAccess.mod(npc);
        var service = mod == null ? null : mod.getApplicationService();
        return service != null && service.getActiveSession(player.getUUID())
                .filter(talk -> npc.getUUID().equals(talk.getNpcEntityUuid())).isPresent();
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
        npc.setTalking(true);
    }

    @Override
    public void tick() {
        npc.getLookControl().setLookAt(player, 30.0F, 40.0F);
    }

    @Override
    public void stop() {
        npc.setTalking(false);
        player = null;
    }
}
