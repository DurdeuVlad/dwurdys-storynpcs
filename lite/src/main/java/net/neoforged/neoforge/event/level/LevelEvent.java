package net.neoforged.neoforge.event.level;

import net.minecraft.world.level.LevelAccessor;
import net.neoforged.bus.api.Event;

public class LevelEvent extends Event {
    private final LevelAccessor level;

    public LevelEvent(LevelAccessor level) { this.level = level; }

    public LevelAccessor getLevel() { return level; }

    public static class Load extends LevelEvent {
        public Load(LevelAccessor level) { super(level); }
    }

    public static class Save extends LevelEvent {
        public Save(LevelAccessor level) { super(level); }
    }
}
