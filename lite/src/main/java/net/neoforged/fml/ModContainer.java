package net.neoforged.fml;

import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class ModContainer {
    private final String version;
    private ModConfigSpec settings;

    public ModContainer(String version) { this.version = version; }

    public record Info(String getVersion) {
        public String getVersion() { return getVersion; }
    }

    public Info getModInfo() { return new Info(version); }

    public void registerConfig(ModConfig.Type type, ModConfigSpec spec) { settings = spec; }

    public ModConfigSpec settings() { return settings; }
}
