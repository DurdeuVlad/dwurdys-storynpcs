package net.neoforged.neoforge.event.entity.living;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;

public class LivingKnockBackEvent extends Event {
    private final LivingEntity entity;
    private float strength;

    public LivingKnockBackEvent(LivingEntity entity, float strength) {
        this.entity = entity;
        this.strength = strength;
    }

    public LivingEntity getEntity() { return entity; }

    public float getStrength() { return strength; }

    public void setStrength(float strength) { this.strength = strength; }
}
