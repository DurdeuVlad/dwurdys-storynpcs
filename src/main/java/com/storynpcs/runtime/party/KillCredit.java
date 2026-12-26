package com.storynpcs.runtime.party;

import com.storynpcs.StoryNpcs;
import com.storynpcs.admin.RuntimeTunables;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcInventory;
import com.storynpcs.domain.npc.NpcInventory.LootFor;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Who gets the kill, and whose loot it is. A kill counts for the player with the last hit and
 * the party members nearby. An NPC that rewards all fighters also counts everyone who hurt it,
 * was hurt by it, or healed one of them.
 */
public final class KillCredit {

    /** How far a healer's help is looked for around the one who got it. */
    private static final double HELP_BLOCKS = 48.0;
    private static final double SPLASH_BLOCKS = 4.0;

    private final StoryNpcs mod;

    public KillCredit(StoryNpcs mod) {
        this.mod = mod;
    }

    /** The players whose quests count this defeat, the one who did it first. */
    public List<ServerPlayer> creditedFor(LivingEntity victim, DamageSource source) {
        return players(victim, source,
                victim instanceof StoryNpcEntity npc && lootFor(npc) == LootFor.FIGHTERS, true);
    }

    /** The players who each get their own drops; empty when they are for whoever comes first. */
    public List<ServerPlayer> lootOwners(StoryNpcEntity npc, DamageSource source) {
        LootFor who = lootFor(npc);
        return who == LootFor.ANYONE ? List.of()
                : players(npc, source, who == LootFor.FIGHTERS, who != LootFor.LAST_HIT);
    }

    private LootFor lootFor(StoryNpcEntity npc) {
        LootFor own = npc.getDefinition().map(NpcDefinition::getInventory)
                .map(NpcInventory::getLootFor).orElse(LootFor.DEFAULT);
        return own != LootFor.DEFAULT ? own
                : switch ((int) mod.getRuntimeTunables().longValue(RuntimeTunables.LOOT_DEFAULT_RULE)) {
                    case 1 -> LootFor.LAST_HIT;
                    case 2 -> LootFor.PARTY;
                    case 3 -> LootFor.FIGHTERS;
                    default -> LootFor.ANYONE;
                };
    }

    private long memoryTicks() {
        return 20 * mod.getRuntimeTunables().longValue(RuntimeTunables.LOOT_FIGHTER_SECONDS);
    }

    private List<ServerPlayer> players(LivingEntity victim, DamageSource source, boolean fighters, boolean parties) {
        Set<ServerPlayer> did = new LinkedHashSet<>();
        ServerPlayer last = playerBehind(source.getEntity());
        if (last == null) last = playerBehind(victim.getKillCredit());
        if (last != null) did.add(last);
        if (fighters && victim instanceof StoryNpcEntity npc) {
            for (UUID id : npc.getFightLog().fighters(npc.level().getGameTime(), memoryTicks())) {
                ServerPlayer fighter = npc.getServer().getPlayerList().getPlayer(id);
                if (fighter != null && fighter.level() == npc.level() && !fighter.isSpectator()) did.add(fighter);
            }
        }
        Set<ServerPlayer> all = new LinkedHashSet<>(did);
        if (parties) {
            for (ServerPlayer player : did) {
                all.addAll(mod.getParties().near(player, victim.level(), victim.position()));
            }
        }
        return List.copyOf(all);
    }

    /** The player, or the one whose companion, pet, arrow or potion did it. */
    static ServerPlayer playerBehind(Entity entity) {
        if (entity instanceof FakePlayer) return null;
        if (entity instanceof ServerPlayer player) return player;
        if (entity == null || entity.getServer() == null) return null;
        if (entity instanceof TraceableEntity shot && shot.getOwner() instanceof ServerPlayer owner) {
            return owner instanceof FakePlayer ? null : owner;
        }
        UUID owner = entity instanceof StoryNpcEntity npc && npc.getFollowerRole() != null
                ? npc.getFollowerRole().getOwnerUuid()
                : entity instanceof OwnableEntity pet ? pet.getOwnerUUID() : null;
        return owner == null ? null : entity.getServer().getPlayerList().getPlayer(owner);
    }

    // ---- who fights ----

    public void onDamage(LivingDamageEvent.Post event) {
        if (event.getNewDamage() <= 0 || event.getEntity().level().isClientSide()) return;
        Entity attacker = event.getSource().getEntity();
        if (event.getEntity() instanceof StoryNpcEntity npc) {
            note(npc, playerBehind(attacker));
        } else if (attacker instanceof StoryNpcEntity npc) {
            note(npc, playerBehind(event.getEntity()));
        }
    }

    /** Such as regeneration from a thrown potion, or from the spell of another mod. */
    public void onEffect(MobEffectEvent.Added event) {
        if (event.getEntity() instanceof ServerPlayer helped && event.getEffectInstance() != null
                && event.getEffectInstance().getEffect().value().getCategory() == MobEffectCategory.BENEFICIAL) {
            noteHelp(playerBehind(event.getEffectSource()), helped);
        }
    }

    /** Instant healing leaves no effect behind, so the potion that breaks is looked at. */
    public void onPotionHit(ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof ThrownPotion potion) || potion.level().isClientSide()) return;
        ServerPlayer thrower = playerBehind(potion);
        if (thrower == null) return;
        var contents = potion.getItem().getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        for (var effect : contents.getAllEffects()) {
            if (effect.getEffect().value().isInstantenous()
                    && effect.getEffect().value().getCategory() == MobEffectCategory.BENEFICIAL) {
                for (ServerPlayer helped : potion.level().getEntitiesOfClass(ServerPlayer.class,
                        potion.getBoundingBox().inflate(SPLASH_BLOCKS, 2.0, SPLASH_BLOCKS))) {
                    noteHelp(thrower, helped);
                }
                return;
            }
        }
    }

    private void noteHelp(ServerPlayer helper, ServerPlayer helped) {
        if (helper == null || helper == helped) return;
        long now = helped.level().getGameTime();
        for (StoryNpcEntity npc : helped.level().getEntitiesOfClass(StoryNpcEntity.class,
                helped.getBoundingBox().inflate(HELP_BLOCKS),
                npc -> npc.getFightLog().fighters(now, memoryTicks()).contains(helped.getUUID()))) {
            note(npc, helper);
        }
    }

    private static void note(StoryNpcEntity npc, ServerPlayer player) {
        if (player != null && !player.isSpectator()) npc.getFightLog().note(player.getUUID(), npc.level().getGameTime());
    }
}
