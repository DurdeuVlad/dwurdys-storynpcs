package net.neoforged.neoforge.event.level;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.neoforged.bus.api.Event;

public abstract class ChunkEvent extends Event {
    private final ChunkAccess chunk;
    private final LevelAccessor level;

    protected ChunkEvent(ChunkAccess chunk, LevelAccessor level) {
        this.chunk = chunk;
        this.level = level;
    }

    public ChunkAccess getChunk() { return chunk; }

    public LevelAccessor getLevel() { return level; }

    /** Nothing sends this: only dungeons ask for it, which Lite does not have. */
    public static final class Unload extends ChunkEvent {
        public Unload(ChunkAccess chunk, LevelAccessor level) { super(chunk, level); }
    }
}
