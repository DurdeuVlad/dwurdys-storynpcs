package net.neoforged.neoforge.event.entity;

import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.Event;

/** Nothing in Lite sends this yet, so what waits for it never happens. */
public final class EntityTravelToDimensionEvent extends Event {
    private final Entity entity;

    public EntityTravelToDimensionEvent(Entity entity) { this.entity = entity; }

    public Entity getEntity() { return entity; }
}
