package net.neoforged.neoforge.event.entity.living;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;

public abstract class MobEffectEvent extends Event {
    /** Lite tells it only for potions that somebody threw: Paper does not say who else gave an effect. */
    public static final class Added extends MobEffectEvent {
        private final LivingEntity entity;
        private final MobEffectInstance effect;
        private final Entity source;

        public Added(LivingEntity entity, MobEffectInstance effect, Entity source) {
            this.entity = entity;
            this.effect = effect;
            this.source = source;
        }

        public LivingEntity getEntity() { return entity; }

        public MobEffectInstance getEffectInstance() { return effect; }

        public Entity getEffectSource() { return source; }
    }
}
