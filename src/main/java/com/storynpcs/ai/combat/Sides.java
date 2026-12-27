package com.storynpcs.ai.combat;

import com.storynpcs.entity.SavedTags;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.ai.FactionRelationshipProvider;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.runtime.job.NpcJobRuntime;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

/** Whose side somebody is on, as an NPC sees it, whether or not it would start a fight over it. */
public final class Sides {

    private Sides() {}

    /**
     * Enemies are: whoever the NPC is fighting, monsters, NPCs of a faction it fights or is at
     * war with, and players its own faction hates.
     */
    public static boolean isEnemy(StoryNpcEntity npc, LivingEntity other) {
        if (other == npc || NpcAttackOnSightGoal.isEmployer(npc, other)) return false;
        if (npc.getThreatManager().getThreatTable().containsKey(other.getUUID())) return true;
        var mod = StoryNpcsAccess.mod(npc);
        var registry = mod != null ? mod.getRegistry() : null;
        if (registry == null) return false;
        NamespacedId faction = npc.getState().getFactionId(registry).orElse(null);
        if (other instanceof Player player) {
            return NpcAttackOnSightGoal.playerHostileStanding(player.getUUID(), faction, registry, mod);
        }
        if (other instanceof StoryNpcEntity neighbour) {
            NamespacedId theirs = neighbour.getState().getFactionId(registry).orElse(null);
            if (theirs == null || theirs.equals(faction)) return false;
            return npc.getDefinition().map(def -> def.getAi().getTargetFactionIds().contains(theirs)).orElse(false)
                    || FactionRelationshipProvider.fromFactions(registry.getAllFactions())
                            .relationship(faction, theirs) == FactionRelationshipProvider.Relationship.HOSTILE;
        }
        return other instanceof Enemy && !isCalledByOwnSide(npc, other);
    }

    /** Who hired the NPC, and NPCs of its own faction, unless they are fighting each other. */
    public static boolean isFriend(StoryNpcEntity npc, LivingEntity other) {
        if (other == npc) return true;
        if (npc.getThreatManager().getThreatTable().containsKey(other.getUUID())) return false;
        if (NpcAttackOnSightGoal.isEmployer(npc, other) || isCalledByOwnSide(npc, other)) return true;
        var mod = StoryNpcsAccess.mod(npc);
        if (mod == null || mod.getRegistry() == null || !(other instanceof StoryNpcEntity neighbour)) return false;
        var own = npc.getState().getFactionId(mod.getRegistry());
        return own.isPresent() && own.equals(neighbour.getState().getFactionId(mod.getRegistry()));
    }

    /** Whether a summoner of the NPC's own faction, or the NPC itself, called this mob. */
    public static boolean isCalledByOwnSide(StoryNpcEntity npc, LivingEntity mob) {
        var callerId = SavedTags.uuid(mob.getPersistentData(), NpcJobRuntime.JOB_SPAWNER_KEY);
        if (!(mob instanceof Mob) || callerId.isEmpty()
                || !(npc.level() instanceof ServerLevel level)) {
            return false;
        }
        var caller = level.getEntity(callerId.get());
        if (caller == npc) return true;
        var mod = StoryNpcsAccess.mod(npc);
        if (mod == null || mod.getRegistry() == null || !(caller instanceof StoryNpcEntity summoner)) return false;
        var own = npc.getState().getFactionId(mod.getRegistry());
        return own.isPresent() && own.equals(summoner.getState().getFactionId(mod.getRegistry()));
    }
}
