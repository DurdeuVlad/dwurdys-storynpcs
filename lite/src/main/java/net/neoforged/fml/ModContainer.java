package net.neoforged.fml;

import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforgespi.language.IModInfo;

public final class ModContainer {
    private final Info info;
    private ModConfigSpec settings;

    public ModContainer(String id, String name, String version) { info = new Info(id, name, version); }

    private record Info(String getModId, String getDisplayName, String getVersion) implements IModInfo {}

    public IModInfo getModInfo() { return info; }

    public void registerConfig(ModConfig.Type type, ModConfigSpec spec) { settings = spec; }

    public ModConfigSpec settings() { return settings; }
}
