package net.neoforged.neoforge.event.entity;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.neoforged.bus.api.Event;

public class EntityEvent extends Event {
    private final Entity entity;

    public EntityEvent(Entity entity) { this.entity = entity; }

    public Entity getEntity() { return entity; }

    public static class Size extends EntityEvent {
        private EntityDimensions size;

        public Size(Entity entity, EntityDimensions size) {
            super(entity);
            this.size = size;
        }

        public EntityDimensions getNewSize() { return size; }

        public void setNewSize(EntityDimensions size) { this.size = size; }
    }
}
