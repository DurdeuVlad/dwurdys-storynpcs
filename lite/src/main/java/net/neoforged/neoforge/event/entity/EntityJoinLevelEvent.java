package net.neoforged.neoforge.event.entity;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

public class EntityJoinLevelEvent extends net.neoforged.bus.api.Event {
    private final Entity entity;
    private final Level level;
    private final boolean fromDisk;

    public EntityJoinLevelEvent(Entity entity, Level level, boolean fromDisk) {
        this.entity = entity;
        this.level = level;
        this.fromDisk = fromDisk;
    }

    public Entity getEntity() { return entity; }

    public Level getLevel() { return level; }

    public boolean loadedFromDisk() { return fromDisk; }
}
