package net.neoforged.neoforge.event.entity.player;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;

/** Somebody sleeps, and the game wants to know whether they still have a bed. */
public final class CanContinueSleepingEvent extends Event {
    private final LivingEntity entity;
    private boolean sleepsOn;

    public CanContinueSleepingEvent(LivingEntity entity, boolean sleepsOn) {
        this.entity = entity;
        this.sleepsOn = sleepsOn;
    }

    public LivingEntity getEntity() { return entity; }

    public boolean mayContinueSleeping() { return sleepsOn; }

    public void setContinueSleeping(boolean sleepsOn) { this.sleepsOn = sleepsOn; }
}
