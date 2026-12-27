package com.storynpcs.ai.combat;

import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.api.event.AssaultWitnessedEvent;
import com.storynpcs.api.event.NpcAggroChangeEvent;
import com.storynpcs.api.event.NpcToleranceWarnEvent;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.domain.npc.TacticalStance;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

import java.util.List;

/**
 * Global combat listener that monitors player assaults, manages accidental hit tolerance,
 * and alerts town guards to defend innocent victims.
 */
public class WitnessProtectionManager {

    @SubscribeEvent
    public static void onLivingDamage(LivingDamageEvent.Pre event) {
        LivingEntity victim = event.getEntity();
        Entity attackerEntity = event.getSource().getEntity();

        if (victim == null || attackerEntity == null || victim == attackerEntity) {
            return;
        }

        if (attackerEntity instanceof LivingEntity attacker && victim instanceof ServerPlayer owner) {
            callCompanions(owner, attacker);
        }

        if (!(attackerEntity instanceof ServerPlayer attackerPlayer)) {
            return;
        }

        rememberAimedAt(attackerPlayer, victim);
        if (victim instanceof Enemy
                || victim instanceof StoryNpcEntity foe && NpcAttackOnSightGoal.isEnemy(foe, attackerPlayer)) {
            callCompanions(attackerPlayer, victim); // fight what the owner fights
        }

        // Creative and spectator players are outside the combat targeting
        // model — guards cannot act on them anyway, so assault bookkeeping
        // and warnings for their hits would be unenforceable noise.
        if (attackerPlayer.isCreative() || attackerPlayer.isSpectator()) {
            return;
        }

        long gameTime = victim.level().getGameTime();

        // 1. Direct hit on an NPC
        if (victim instanceof StoryNpcEntity npcVictim) {
            if (isMishap(npcVictim, attackerPlayer, event.getSource().getDirectEntity() == attackerPlayer)) {
                return;
            }
            handleDirectNpcHit(npcVictim, attackerPlayer, gameTime);
            if (isFighting(npcVictim, attackerPlayer)) {
                callCompanions(attackerPlayer, npcVictim); // the hit started a fight
            }
            return;
        }

        // 2. Player versus player: only the victim's own companions react.
        if (victim instanceof ServerPlayer) {
            return;
        }

        // 3. Witnessed assault on an innocent entity/player. Whoever stands in
        // the sweep of a sword aimed at a monster or an enemy was not assaulted.
        LivingEntity aimedAt = aimedAtBeside(attackerPlayer, victim);
        boolean sweptByAccident = aimedAt instanceof Enemy || aimedAt != null && isAfter(aimedAt, attackerPlayer);
        if (isInnocentVictim(victim) && !sweptByAccident) {
            handleWitnessedAssault(victim, attackerPlayer, gameTime);
        }
    }

    /**
     * A sweeping sword hits its aimed-at target first and the bystanders after
     * it in the same tick, but the game notes the target only at the end. Noting
     * it at the first hit lets the later ones be told apart.
     */
    private static void rememberAimedAt(ServerPlayer attacker, LivingEntity victim) {
        if (attacker.getLastHurtMob() == null || attacker.getLastHurtMobTimestamp() != attacker.tickCount) {
            attacker.setLastHurtMob(victim);
        }
    }

    /**
     * Whether the hit was an accident of a shared fight: the sweep of a sword
     * aimed at a common enemy, or any hit while the two fight side by side, where
     * allies constantly step in front of each other's weapons. Such hits are
     * never held against the player.
     */
    private static boolean isMishap(StoryNpcEntity npc, ServerPlayer attacker, boolean melee) {
        if (isFighting(npc, attacker) || NpcAttackOnSightGoal.isEnemy(npc, attacker)) {
            return false;
        }
        LivingEntity aimedAt = melee ? aimedAtBeside(attacker, npc) : null;
        return aimedAt != null && isFoeOf(npc, aimedAt) || fightsBeside(npc, attacker)
                || npc.getThreatManager().isComrade(attacker.getUUID(), npc.level().getGameTime());
    }

    /**
     * Whether a player's sword is sweeping past this NPC right now although it
     * stands on the player's side: hired by them, or fighting the same enemy.
     * Swords spare such an NPC, as they spare members of the player's team.
     */
    public static boolean isSparedBySweep(StoryNpcEntity npc, net.minecraft.world.entity.player.Player player) {
        return player instanceof ServerPlayer attacker && aimedAtBeside(attacker, npc) != null
                && (isOwnedBy(npc, attacker) || isMishap(npc, attacker, true));
    }

    /** What the player's current swing was aimed at when it hit {@code bystander} as well, or null. */
    private static LivingEntity aimedAtBeside(ServerPlayer attacker, LivingEntity bystander) {
        LivingEntity aimedAt = attacker.getLastHurtMob();
        return aimedAt != bystander && attacker.getLastHurtMobTimestamp() == attacker.tickCount ? aimedAt : null;
    }

    /** Whether the NPC is busy with an enemy that the player has just hit, or that is after the player. */
    private static boolean fightsBeside(StoryNpcEntity npc, ServerPlayer player) {
        var targetId = npc.getThreatManager().getCurrentTarget().orElse(null);
        return targetId != null && npc.level() instanceof net.minecraft.server.level.ServerLevel level
                && level.getEntity(targetId) instanceof LivingEntity foe && foe != player
                && foughtBy(foe, player);
    }

    private static boolean foughtBy(LivingEntity foe, ServerPlayer player) {
        return isAfter(foe, player) || foe.getKillCredit() == player;
    }

    /** A monster, or whatever this NPC already fights or would attack on sight. */
    private static boolean isFoeOf(StoryNpcEntity npc, LivingEntity other) {
        return other instanceof Enemy || isFighting(npc, other)
                || npc.getThreatManager().getThreatTable().containsKey(other.getUUID())
                || other instanceof StoryNpcEntity otherNpc && NpcAttackOnSightGoal.isEnemy(npc, otherNpc);
    }

    private static boolean isFighting(StoryNpcEntity npc, LivingEntity other) {
        return npc.getThreatManager().getCurrentTarget().filter(other.getUUID()::equals).isPresent();
    }

    /** Whether the mob or NPC has chosen this player as its target. */
    static boolean isAfter(LivingEntity mob, ServerPlayer player) {
        return mob instanceof StoryNpcEntity npc ? !npc.isHiddenDefeat() && isFighting(npc, player)
                : mob instanceof net.minecraft.world.entity.Mob other && other.getTarget() == player;
    }

    /** Whether the mob or NPC is after the player or one of the player's companions. */
    static boolean threatensSideOf(LivingEntity mob, ServerPlayer owner) {
        if (isAfter(mob, owner)) {
            return true;
        }
        var target = mob instanceof StoryNpcEntity npc && !npc.isHiddenDefeat()
                ? npc.getThreatManager().getCurrentTarget().map(owner.level()::getEntity).orElse(null)
                : mob instanceof net.minecraft.world.entity.Mob other ? other.getTarget() : null;
        return target instanceof StoryNpcEntity companion && isOwnedBy(companion, owner);
    }

    /**
     * Sends the owner's companions within their authored ally-defense radius
     * after {@code foe}. Creative and spectator players are never targeted,
     * and companions of the same owner never fight each other.
     */
    private static void callCompanions(ServerPlayer owner, LivingEntity foe) {
        if (!mayBeFought(owner, foe)) {
            return;
        }
        for (StoryNpcEntity npc : owner.level().getEntitiesOfClass(StoryNpcEntity.class,
                owner.getBoundingBox().inflate(64.0), n -> isOwnedBy(n, owner))) {
            if (standsReadyFor(npc, owner)) {
                // One enemy at a time: a companion that ran to every new attacker would finish none.
                boolean busy = npc.getThreatManager().getCurrentTarget().isPresent() && !isFighting(npc, foe);
                npc.getThreatManager().addThreat(foe.getUUID(), busy ? 10 : 100);
            }
        }
    }

    /** Everyone but the owner, their other companions and pets, and players who cannot be fought. */
    static boolean mayBeFought(ServerPlayer owner, LivingEntity foe) {
        return foe != owner && !(foe instanceof ServerPlayer p && (p.isCreative() || p.isSpectator()))
                && !(foe instanceof StoryNpcEntity other && isOwnedBy(other, owner))
                && !(foe instanceof net.minecraft.world.entity.OwnableEntity pet
                        && pet.getOwnerReference() != null
                        && owner.getUUID().equals(pet.getOwnerReference().getUUID()));
    }

    /** Whether this companion is on duty and close enough to defend its owner. */
    static boolean standsReadyFor(StoryNpcEntity npc, ServerPlayer owner) {
        var ai = npc.getDefinition().map(d -> d.getAi()).orElse(null);
        return ai != null && defendsOwner(npc, ai) && !npc.isCompanionPaused() && !npc.isHiddenDefeat()
                && owner.distanceToSqr(npc) <= (double) ai.getAllyDefenseRadius() * ai.getAllyDefenseRadius();
    }

    private static boolean isOwnedBy(StoryNpcEntity npc, ServerPlayer owner) {
        return npc.getFollowerRole() != null && npc.getFollowerRole().isOwnedBy(owner.getUUID());
    }

    /** Either the authored AI flag, or a companion profile that is not passive. */
    private static boolean defendsOwner(StoryNpcEntity npc, NpcAi ai) {
        var profile = npc.getCompanionProfile();
        return ai.isDefendOwner() || profile != null && profile.getStance() != TacticalStance.PASSIVE;
    }

    /**
     * Whether a damaged entity counts as an "innocent victim" town guards
     * will defend. {@link Enemy} is the vanilla hostile-mob marker — zombies,
     * creepers, slimes, ghasts, shulkers, and the neutral-hostile
     * {@code Monster} subclasses (endermen, zombified piglins) — and
     * {@link ArmorStand} is a decorative {@code LivingEntity}, not a
     * creature. Guards do not punish players for slaying monsters or
     * adjusting armor stands; everyone else — players, villagers, animals,
     * golems, pets — is protected.
     */
    static boolean isInnocentVictim(LivingEntity victim) {
        return victim != null && isInnocentVictimClass(victim.getClass());
    }

    /** Class-level form of {@link #isInnocentVictim(LivingEntity)}. */
    static boolean isInnocentVictimClass(Class<?> victimClass) {
        if (victimClass == null) return false;
        if (ArmorStand.class.isAssignableFrom(victimClass)) return false;
        return !Enemy.class.isAssignableFrom(victimClass);
    }

    public static void handleDirectNpcHit(StoryNpcEntity npc, ServerPlayer attacker, long gameTime) {
        // A hidden-defeat statue is not provocable — bypass-invulnerability
        // hits reach this handler below the hurt() threat guard, so strikes,
        // rules, and threat bookkeeping must all be suppressed here too.
        if (npc.isHiddenDefeat() || isOwnedBy(npc, attacker)) {
            return; // an employer's stray hit is not a declaration of war
        }
        var defOpt = npc.getDefinition();
        NpcAi ai = defOpt.map(d -> d.getAi()).orElse(null);
        if (ai == null || ai.getTacticalStance() == TacticalStance.PASSIVE) {
            return;
        }

        // B7 panic/avoid vocabulary: a panicking or avoiding NPC flees through
        // its goal instead of retaliating — strike/rule/threat bookkeeping is
        // suppression-equivalent to the PASSIVE stance.
        if (ai.isPanicOnHurt() || ai.isAvoidTargets()) {
            return;
        }

        NamespacedId npcId = null;
        try {
            npcId = NamespacedId.of(npc.getDefinitionId());
        } catch (Exception ignored) {}

        String npcName = npc.getName().getString();

        // Check if data-driven BehaviorRules are defined on the NPC
        if (defOpt.isPresent() && defOpt.get().getRules() != null && !defOpt.get().getRules().isEmpty()) {
            com.storynpcs.domain.rule.RuleContext ctx = new com.storynpcs.domain.rule.RuleContext(
                    npcId, npcName, npc.getHealth(), npc.getMaxHealth());
            ctx.setActorUuid(attacker.getUUID());
            ctx.setGameTime(gameTime);
            ctx.setPlayerActor(true);
            ctx.setStrikesAgainstNpc(npc.getThreatManager().getStrikes(attacker.getUUID()) + 1);

            final NamespacedId finalNpcId = npcId;
            final com.storynpcs.domain.npc.NpcDefinition def = defOpt.get();

            ctx.setActionHandler(new com.storynpcs.domain.rule.RuleActionHandler() {
                @Override
                public void onSendMessage(java.util.UUID targetActor, String message, boolean actionBar) {
                    if (targetActor != null && targetActor.equals(attacker.getUUID())) {
                        attacker.sendSystemMessage(Component.literal(message), actionBar);
                    } else {
                        npc.level().players().forEach(p -> {
                            if (p.distanceToSqr(npc) <= 16 * 16) {
                                p.sendSystemMessage(Component.literal(message));
                            }
                        });
                    }
                }

                @Override
                public void onAddThreat(java.util.UUID targetActor, double amount) {
                    if (targetActor != null) {
                        npc.getThreatManager().addThreat(targetActor, (int) amount);
                    }
                }

                @Override
                public void onShoutAlert(double radius, String message) {
                    double safeRadius = Math.max(1.0, Math.min(64.0, radius));
                    npc.level().getEntitiesOfClass(
                            StoryNpcEntity.class,
                            npc.getBoundingBox().inflate(safeRadius),
                            other -> other != npc && !other.isHiddenDefeat()
                    ).forEach(other -> other.getThreatManager().addThreat(attacker.getUUID(), 100));
                    npc.level().players().forEach(p -> {
                        if (p.distanceToSqr(npc) <= safeRadius * safeRadius) {
                            p.sendSystemMessage(Component.literal("§e[" + npcName + "]§c " + message));
                        }
                    });
                }

                @Override
                public void onYieldCombat(double healFraction, String dialogue) {
                    npc.getThreatManager().forgive(attacker.getUUID());
                    if (healFraction > 0.0) {
                        npc.setHealth((float) (npc.getMaxHealth() * healFraction));
                    }
                    if (dialogue != null && !dialogue.isBlank()) {
                        attacker.sendSystemMessage(Component.literal("§e[" + npcName + "]§a " + dialogue));
                    }
                }

                @Override
                public void onChangeStance(TacticalStance newStance) {
                    // VULN-55: store per-entity stance override on the entity's state — NOT on the shared NpcDefinition singleton
                    npc.getState().setTacticalStanceOverride(newStance);
                }

                @Override
                public void onAdjustFaction(NamespacedId factionId, int delta) {
                    var mod = StoryNpcsAccess.mod(attacker);
                    if (mod == null || mod.getApplicationService() == null) {
                        return;
                    }
                    try {
                        mod.getApplicationService().adjustFactionReputation(attacker.getUUID(), factionId, delta);
                    } catch (RuntimeException rejected) {
                        // A rule targeting a missing faction (or a rejected mutation) is
                        // content/config feedback — it must not crash the damage pipeline.
                        System.err.println("[StoryNPCs] rule faction adjustment rejected for "
                                + npcName + ": " + rejected.getMessage());
                    }
                }
            });

            com.storynpcs.domain.rule.RuleEngine engine = new com.storynpcs.domain.rule.RuleEngine();
            var summary = engine.evaluate(def.getRules(), com.storynpcs.domain.rule.TriggerType.ON_DAMAGED, ctx);
            if (summary.hasTriggered()) {
                // Advance hit count tracking
                npc.getThreatManager().evaluateHit(attacker.getUUID(), gameTime, 9999, 100);
                return;
            }
        }

        // Default stance-based tolerance logic. An NPC that attacks this player on
        // sight takes no hit for an accident: it fights back at once, without a word.
        boolean enemy = NpcAttackOnSightGoal.isEnemy(npc, attacker);
        // The fight of a boss begins with the first blow.
        int tolerance = enemy || npc.bossBattle().boss() != null ? 0 : ai.getStrikeTolerance();
        ThreatManager.CombatReaction reaction = npc.getThreatManager().evaluateHit(
                attacker.getUUID(),
                gameTime,
                tolerance,
                ai.getToleranceWindowTicks()
        );

        if (reaction == ThreatManager.CombatReaction.TOLERATED_WARN) {
            int strikes = npc.getThreatManager().getStrikes(attacker.getUUID());
            attacker.sendSystemMessage(Component.translatable("message.storynpcs.combat.warning",
                    npc.getName(), strikes, tolerance + 1), true);
            if (StoryNpcsAccess.mod(attacker) != null && npcId != null) {
                StoryNpcsAccess.mod(attacker).getEventPublisher().publish(new NpcToleranceWarnEvent(npcId, attacker.getUUID(), strikes, tolerance));
            }
        } else {
            // Said once: it needs something that went before, and in the middle of a fight it is only noise.
            if (tolerance > 0 && npc.getThreatManager().getStrikes(attacker.getUUID()) == tolerance + 1) {
                attacker.sendSystemMessage(Component.translatable("message.storynpcs.combat.retaliation", npc.getName()), true);
            }
            if (StoryNpcsAccess.mod(attacker) != null && npcId != null) {
                StoryNpcsAccess.mod(attacker).getEventPublisher().publish(new NpcAggroChangeEvent(npcId, attacker.getUUID(), true, "RETALIATION_THRESHOLD_EXCEEDED"));
            }
        }
    }

    public static void handleWitnessedAssault(LivingEntity victim, ServerPlayer attacker, long gameTime) {
        // Scan bound: allyDefenseRadius is authored-bounded to <= 64, so the
        // world query never exceeds it; each guard then honors its own radius.
        int maxScanRadius = 64;
        List<StoryNpcEntity> guards = victim.level().getEntitiesOfClass(
                StoryNpcEntity.class,
                victim.getBoundingBox().inflate(maxScanRadius),
                npc -> {
                    if (!npc.isAlive() || npc.isHiddenDefeat() || isOwnedBy(npc, attacker)) return false;
                    var def = npc.getDefinition();
                    if (def.isEmpty() || def.get().getAi() == null) return false;
                    var ai = def.get().getAi();
                    if (!ai.isDefendAllies()) return false;
                    TacticalStance stance = npc.getState().getEffectiveTacticalStance(
                            com.storynpcs.StoryNpcsAccess.mod(attacker) != null
                                    ? com.storynpcs.StoryNpcsAccess.mod(attacker).getRegistry() : null);
                    if (stance == null) stance = ai.getTacticalStance();
                    if (stance != TacticalStance.GUARD && stance != TacticalStance.DEFENSIVE) return false;
                    // Honor the authored bounded radius — never the scan bound
                    // itself. Both authored bounds apply: the assault must fall
                    // inside the guard's witness detection radius AND inside its
                    // ally-defense radius (0 in either disables the response).
                    double radius = guardWitnessRadius(ai);
                    return radius > 0 && npc.distanceToSqr(victim) <= radius * radius;
                }
        );

        for (StoryNpcEntity guard : guards) {
            if (guard.hasLineOfSight(victim) || guard.hasLineOfSight(attacker)) {
                var defOpt = guard.getDefinition();
                NamespacedId guardId = null;
                try {
                    guardId = NamespacedId.of(guard.getDefinitionId());
                } catch (Exception ignored) {}

                String guardName = guard.getName().getString();

                if (defOpt.isPresent() && defOpt.get().getRules() != null && !defOpt.get().getRules().isEmpty()) {
                    com.storynpcs.domain.rule.RuleContext ctx = new com.storynpcs.domain.rule.RuleContext(
                            guardId, guardName, guard.getHealth(), guard.getMaxHealth());
                    ctx.setActorUuid(attacker.getUUID());
                    ctx.setVictimUuid(victim.getUUID());
                    ctx.setGameTime(gameTime);
                    ctx.setPlayerActor(true);

                    final NamespacedId finalGuardId = guardId;
                    ctx.setActionHandler(new com.storynpcs.domain.rule.RuleActionHandler() {
                        @Override
                        public void onSendMessage(java.util.UUID targetActor, String message, boolean actionBar) {
                            if (targetActor != null && targetActor.equals(attacker.getUUID())) {
                                attacker.sendSystemMessage(Component.literal(message), actionBar);
                            }
                        }

                        @Override
                        public void onAddThreat(java.util.UUID targetActor, double amount) {
                            if (targetActor != null) {
                                guard.getThreatManager().addThreat(targetActor, (int) amount);
                            }
                        }

                        @Override
                        public void onShoutAlert(double radius, String message) {
                            attacker.sendSystemMessage(Component.literal("§e[" + guardName + "]§c " + message), true);
                        }
                    });

                    com.storynpcs.domain.rule.RuleEngine engine = new com.storynpcs.domain.rule.RuleEngine();
                    var summary = engine.evaluate(defOpt.get().getRules(), com.storynpcs.domain.rule.TriggerType.ON_WITNESS_ASSAULT, ctx);
                    if (summary.hasTriggered()) {
                        if (StoryNpcsAccess.mod(attacker) != null && guardId != null) {
                            StoryNpcsAccess.mod(attacker).getEventPublisher().publish(new AssaultWitnessedEvent(guardId, attacker.getUUID(), victim.getUUID()));
                        }
                        continue;
                    }
                }

                guard.getThreatManager().addThreat(attacker.getUUID(), 150);

                attacker.sendSystemMessage(Component.translatable("message.storynpcs.combat.assault_witnessed", guard.getName()), true);

                if (StoryNpcsAccess.mod(attacker) != null && guardId != null) {
                    StoryNpcsAccess.mod(attacker).getEventPublisher().publish(new AssaultWitnessedEvent(guardId, attacker.getUUID(), victim.getUUID()));
                    StoryNpcsAccess.mod(attacker).getEventPublisher().publish(new NpcAggroChangeEvent(guardId, attacker.getUUID(), true, "UNLAWFUL_ASSAULT_WITNESSED"));
                }
            }
        }
    }

    /**
     * Effective guard↔victim distance for an assault response: the tighter of
     * the authored witness radius (assault detection range) and the authored
     * ally-defense radius (defense engagement range). Either bound at 0
     * disables the response entirely.
     */
    static double guardWitnessRadius(NpcAi ai) {
        if (ai == null) return 0;
        return Math.min(ai.getAllyDefenseRadius(), ai.getWitnessRadius());
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity deceased = event.getEntity();
        if (deceased == null || deceased.level().isClientSide()) return;
        java.util.UUID deadUuid = deceased.getUUID();
        // Clear threat across all nearby StoryNPCs within 64 blocks
        deceased.level().getEntitiesOfClass(
                StoryNpcEntity.class,
                deceased.getBoundingBox().inflate(64.0)
        ).forEach(npc -> {
            if (isFighting(npc, deceased)) {
                // Between two enemies the NPC has no target; it still knows who fought along.
                deceased.level().players().stream()
                        .filter(p -> p instanceof ServerPlayer player && foughtBy(deceased, player))
                        .forEach(p -> npc.getThreatManager().rememberComrade(
                                p.getUUID(), deceased.level().getGameTime()));
            }
            npc.getThreatManager().forgive(deadUuid);
        });
    }
}
