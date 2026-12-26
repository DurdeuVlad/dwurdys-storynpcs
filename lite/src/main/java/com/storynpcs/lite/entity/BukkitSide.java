package com.storynpcs.lite.entity;

import net.minecraft.world.entity.Entity;
import org.bukkit.craftbukkit.entity.CraftEntity;

import java.lang.reflect.Field;

/** Gives an entity its Bukkit side, which Paper would otherwise choose by the entity's type. */
final class BukkitSide {
    private static final Field KEPT = field();

    private BukkitSide() {}

    private static Field field() {
        try {
            Field field = Entity.class.getDeclaredField("bukkitEntity");
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("This is not the Paper version StoryNPCs Lite was built for", e);
        }
    }

    static CraftEntity set(Entity entity, CraftEntity side) {
        try {
            KEPT.set(entity, side);
            return side;
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }
}
