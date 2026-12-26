package com.storynpcs.ai.combat;

import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.ability.AbilityTrigger;
import com.storynpcs.domain.ability.NpcAbility;
import com.storynpcs.domain.animation.AnimationMoment;
import com.storynpcs.domain.npc.NpcEmote;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.integration.Integrations;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The spell that an NPC is casting, if any. What the spell does is up to the mod it comes from; this
 * keeps the NPC turned to its target and ends the spell when the fight is over.
 */
public final class NpcSpellcasting {

    /** Between the end of a spell and the next one, whatever the pauses of the spells are. */
    private static final int REST_TICKS = 20;

    private final StoryNpcEntity npc;
    /** Who the running spell is meant for; null when there is none. */
    private LivingEntity target;
    private long restsUntil = Long.MIN_VALUE;
    private boolean brokenOff;

    public NpcSpellcasting(StoryNpcEntity npc) { this.npc = npc; }

    /** Also true for the ticks of a spell that takes no time to prepare. */
    public boolean isCasting() { return target != null; }

    /** Whether the last spell ended early: by Counterspell, or because the fight was over. */
    public boolean wasBrokenOff() { return brokenOff; }

    public boolean isFree() {
        return !isCasting() && npc.level().getGameTime() >= restsUntil && canFight(npc);
    }

    /** Whether its spells can work on this server. */
    public boolean isPossible() {
        Integrations mods = mods();
        return mods != null && mods.spellsWork();
    }

    /** @return false when the spell did not come about */
    public boolean start(NpcAbility ability, LivingEntity at) {
        Integrations mods = mods();
        if (mods == null || !isTarget(at)) return false;
        // Who hits the NPC is close or in sight; anybody else may be behind a wall.
        if (ability.getTrigger() != AbilityTrigger.DAMAGED && !npc.getSensing().hasLineOfSight(at)) return false;
        face(at);
        // Creatures that a spell calls look here for whom to attack.
        npc.setTarget(at);
        npc.setLastHurtMob(at);
        int ticks = mods.startSpell(npc, at, ability.getSpell(), ability.effectiveLevel());
        if (ticks < 0) {
            npc.setTarget(null);
            return false;
        }
        target = at;
        brokenOff = false;
        npc.playMoment(AnimationMoment.ATTACKING);
        if (ticks == 0) npc.swing(InteractionHand.MAIN_HAND);
        else npc.playEmote(NpcEmote.POINT, ticks);
        return true;
    }

    /** Every tick of the NPC. */
    public void tick() {
        if (!isCasting()) return;
        if (!canFight(npc) || !isTarget(target)) {
            stop();
            return;
        }
        face(target);
        Integrations mods = mods();
        if (mods == null || !mods.continueSpell(npc, target)) over();
    }

    /** Breaks off the running spell. */
    public void stop() {
        if (!isCasting()) return;
        Integrations mods = mods();
        if (mods != null) mods.stopSpell(npc);
        if (npc.activeEmote() == NpcEmote.POINT) npc.stopEmote();
        brokenOff = true;
        over();
    }

    private void over() {
        target = null;
        npc.setTarget(null);
        restsUntil = npc.level().getGameTime() + REST_TICKS;
    }

    private Integrations mods() {
        var mod = StoryNpcsAccess.mod(npc);
        return mod == null ? null : mod.getIntegrations();
    }

    private static boolean canFight(StoryNpcEntity npc) {
        return npc.isAlive() && !npc.isRemoved() && !npc.isHiddenDefeat();
    }

    private boolean isTarget(LivingEntity entity) {
        return entity.isAlive() && !entity.isRemoved() && entity.level() == npc.level()
                && !(entity instanceof StoryNpcEntity other && other.isHiddenDefeat())
                && !(entity instanceof Player player && (player.isCreative() || player.isSpectator()));
    }

    /** Spells fly where the caster looks. */
    private void face(LivingEntity at) {
        Vec3 way = at.getBoundingBox().getCenter().subtract(npc.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(way.z, way.x)) - 90;
        npc.setYRot(yaw);
        npc.setYHeadRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setXRot((float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
    }
}
