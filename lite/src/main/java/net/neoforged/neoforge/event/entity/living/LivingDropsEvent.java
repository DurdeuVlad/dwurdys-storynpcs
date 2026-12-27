package net.neoforged.neoforge.event.entity.living;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.bus.api.Event;

import java.util.Collection;

/** What somebody leaves behind who died. */
public final class LivingDropsEvent extends Event {
    private final LivingEntity entity;
    private final Collection<ItemEntity> drops;

    /** @param drops can be added to */
    public LivingDropsEvent(LivingEntity entity, Collection<ItemEntity> drops) {
        this.entity = entity;
        this.drops = drops;
    }

    public LivingEntity getEntity() { return entity; }

    public Collection<ItemEntity> getDrops() { return drops; }
}
