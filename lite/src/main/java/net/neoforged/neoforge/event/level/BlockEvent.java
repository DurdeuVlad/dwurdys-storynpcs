package net.neoforged.neoforge.event.level;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import net.neoforged.bus.api.Event;

public abstract class BlockEvent extends Event {
    private final LevelAccessor level;
    private final BlockPos pos;

    protected BlockEvent(LevelAccessor level, BlockPos pos) {
        this.level = level;
        this.pos = pos;
    }

    public LevelAccessor getLevel() { return level; }

    public BlockPos getPos() { return pos; }

    /** Nothing sends this: only dungeons ask for it, which Lite does not have. */
    public static final class EntityPlaceEvent extends BlockEvent {
        private final Entity entity;

        public EntityPlaceEvent(LevelAccessor level, BlockPos pos, Entity entity) {
            super(level, pos);
            this.entity = entity;
        }

        public Entity getEntity() { return entity; }
    }
}
