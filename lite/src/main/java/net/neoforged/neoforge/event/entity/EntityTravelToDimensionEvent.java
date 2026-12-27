package net.neoforged.neoforge.event.entity;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.Event;

/** Nothing in Lite sends this yet, so what waits for it never happens. */
public final class EntityTravelToDimensionEvent extends Event {
    private final Entity entity;
    private final ResourceKey<Level> dimension;

    public EntityTravelToDimensionEvent(Entity entity, ResourceKey<Level> dimension) {
        this.entity = entity;
        this.dimension = dimension;
    }

    public Entity getEntity() { return entity; }

    public ResourceKey<Level> getDimension() { return dimension; }
}
