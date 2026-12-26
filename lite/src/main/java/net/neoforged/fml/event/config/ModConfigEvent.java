package net.neoforged.fml.event.config;

import net.neoforged.bus.api.Event;
import net.neoforged.fml.config.ModConfig;

public abstract class ModConfigEvent extends Event {
    private final ModConfig config;

    ModConfigEvent(ModConfig config) { this.config = config; }

    public ModConfig getConfig() { return config; }

    /** The file changed, by a command or in an editor. */
    public static final class Reloading extends ModConfigEvent {
        public Reloading(ModConfig config) { super(config); }
    }
}
