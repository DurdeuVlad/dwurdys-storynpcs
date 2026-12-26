package net.neoforged.neoforge.event.entity.living;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;

public abstract class LivingDamageEvent extends Event {
    public static class Pre extends LivingDamageEvent {
        private final LivingEntity entity;
        private final DamageSource source;
        private float damage;

        public Pre(LivingEntity entity, DamageSource source, float damage) {
            this.entity = entity;
            this.source = source;
            this.damage = damage;
        }

        public LivingEntity getEntity() { return entity; }

        public DamageSource getSource() { return source; }

        public float getNewDamage() { return damage; }

        public void setNewDamage(float damage) { this.damage = damage; }
    }
    /** After it was hurt. */
    public static class Post extends LivingDamageEvent {
        private final LivingEntity entity;
        private final DamageSource source;
        private final float damage;

        public Post(LivingEntity entity, DamageSource source, float damage) {
            this.entity = entity;
            this.source = source;
            this.damage = damage;
        }

        public LivingEntity getEntity() { return entity; }

        public DamageSource getSource() { return source; }

        public float getInflictedDamage() { return damage; }
    }
}
