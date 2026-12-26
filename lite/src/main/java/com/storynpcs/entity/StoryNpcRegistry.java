package com.storynpcs.entity;

import com.storynpcs.lite.entity.NpcType;
import net.minecraft.world.entity.EntityType;
import net.neoforged.bus.api.IEventBus;

import java.util.function.Supplier;

/**
 * Replaces the mod's class of this name, which registers types of its own. A player without the
 * mod could not even join a server that has one more type, so here an NPC goes by the vanilla type
 * closest to it and only the server knows it is something else.
 */
public final class StoryNpcRegistry {
    private StoryNpcRegistry() {}

    public static final Supplier<NpcType<StoryNpcEntity>> STORY_NPC = holding(NpcType.of(
            StoryNpcEntity.class, EntityType.MANNEQUIN, level -> new StoryNpcEntity(EntityType.ZOMBIE, level)));
    /** Only handed to the constructor, which never makes anything with it. */
    @SuppressWarnings("unchecked")
    public static final Supplier<EntityType<NpcProjectileEntity>> NPC_PROJECTILE =
            holding((EntityType<NpcProjectileEntity>) (EntityType<?>) EntityType.ARROW);
    public static final Supplier<EntityType<?>> NPC_CHAIR_MOUNT = holding(EntityType.ITEM_DISPLAY);
    public static final Supplier<EntityType<net.minecraft.world.entity.decoration.Mannequin>> NPC_FAKE_LIVING =
            holding(EntityType.MANNEQUIN);

    private static <T> Supplier<T> holding(T value) { return () -> value; }

    public static void register(IEventBus modEventBus) {}
}
