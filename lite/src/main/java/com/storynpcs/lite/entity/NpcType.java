package com.storynpcs.lite.entity;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;
import org.bukkit.event.entity.CreatureSpawnEvent;

import java.util.function.Function;

/** What the mod's code expects of an entity type, for one that Minecraft does not know. */
public interface NpcType<T extends Entity> extends EntityTypeTest<Entity, T> {
    T create(Level level, EntitySpawnReason reason);

    EntityDimensions getDimensions();

    static <T extends Entity> NpcType<T> of(Class<T> kind, EntityType<?> shown, Function<Level, T> maker) {
        return new NpcType<>() {
            @Override public T create(Level level, EntitySpawnReason reason) {
                T made = maker.apply(level);
                made.spawnReason = CreatureSpawnEvent.SpawnReason.CUSTOM;
                return made;
            }

            @Override public EntityDimensions getDimensions() { return shown.getDimensions(); }

            @Override public T tryCast(Entity entity) { return kind.isInstance(entity) ? kind.cast(entity) : null; }

            @Override public Class<? extends Entity> getBaseClass() { return kind; }
        };
    }
}
