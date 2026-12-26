package com.storynpcs.runtime.job;

import com.storynpcs.ai.combat.Sides;
import com.storynpcs.domain.job.JobConfig;
import com.storynpcs.domain.job.JobEffect;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.runtime.NpcGestures;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;

/** HEALER job: heals and gives effects to those around the NPC. */
final class HealerWork {

    private HealerWork() {}

    static void run(StoryNpcEntity npc, ServerLevel level, JobConfig config) {
        double radius = config.getEffectRadiusBlocks();
        for (LivingEntity patient : level.getEntitiesOfClass(LivingEntity.class,
                npc.getBoundingBox().inflate(radius),
                other -> other.isAlive() && other.distanceToSqr(npc) <= radius * radius
                        && treats(npc, other, config.getHealWho()))) {
            treat(npc, patient, config);
        }
    }

    private static boolean treats(StoryNpcEntity npc, LivingEntity other, JobConfig.HealWho who) {
        if (other instanceof ArmorStand || other.isSpectator()
                || other instanceof StoryNpcEntity neighbour && neighbour.isHiddenDefeat()) {
            return false;
        }
        return switch (who) {
            case PLAYERS -> other instanceof Player;
            case FRIENDS -> (other instanceof Player || other instanceof StoryNpcEntity) && !Sides.isEnemy(npc, other);
            case ENEMIES -> !(other instanceof Player player && player.isCreative()) && Sides.isEnemy(npc, other);
            case EVERYONE -> true;
        };
    }

    private static void treat(StoryNpcEntity npc, LivingEntity patient, JobConfig config) {
        boolean enemy = config.getHealWho() == JobConfig.HealWho.ENEMIES;
        boolean healed = false;
        if (!enemy && config.getHealAmount() > 0 && patient.getHealth() < patient.getMaxHealth()) {
            patient.heal((float) config.getHealAmount());
            healed = true;
        }
        boolean changed = false;
        for (JobEffect effect : config.getHealEffects()) {
            changed |= apply(npc, patient, effect, config.getHealEffectTicks());
        }
        if (healed) {
            NpcGestures.heal(npc, patient);
        } else if (changed) {
            NpcGestures.enchant(npc, patient, enemy);
        }
    }

    /** Whether the patient did not have the effect before. Unknown effects do nothing. */
    private static boolean apply(StoryNpcEntity npc, LivingEntity patient, JobEffect effect, int ticks) {
        var id = ResourceLocation.fromNamespaceAndPath(effect.effect().getNamespace(), effect.effect().getPath());
        var type = BuiltInRegistries.MOB_EFFECT.getHolder(id).orElse(null);
        if (type == null) return false;
        boolean isNew = !patient.hasEffect(type);
        // Healing or harming at once is a matter of one tick; a longer one would strike every tick.
        int duration = type.value().isInstantenous() ? 1 : ticks;
        return patient.addEffect(new MobEffectInstance(type, duration, effect.amplifier(), true, true, true), npc)
                && isNew;
    }
}
