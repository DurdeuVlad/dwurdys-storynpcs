package com.storynpcs.config;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModContainer;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ConfigFileTypeHandler;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.loading.FMLConfig;
import net.minecraftforge.fml.loading.FMLPaths;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;

import java.nio.file.Path;
import java.util.function.Function;

/**
 * A settings file that Forge 1.20.1 opens and closes, but does not watch and does not write by itself.
 *
 * <p>Forge's own way loses settings: its watcher empties them on a thread of its own while it reads
 * the file again, and whoever saves at that moment saves the defaults. That happens on a busy server
 * after a command, at the first start with the file of a modpack, and when somebody edits the file.
 * An edit that the watcher misses is undone when the server stops. {@link SettingsText} does it instead.
 */
public final class SafeModConfig extends ModConfig {

    private static final int TICKS_PER_LOOK = 20;

    private final ForgeConfigSpec spec;
    private final ConfigFileTypeHandler handler = new Handler();
    private int ticks;

    private SafeModConfig(Type type, ForgeConfigSpec spec, ModContainer container) {
        super(type, spec, container);
        this.spec = spec;
    }

    /** Instead of {@link ModLoadingContext#registerConfig}. */
    public static SafeModConfig register(Type type, ForgeConfigSpec spec) {
        ModContainer container = ModLoadingContext.get().getActiveContainer();
        var config = new SafeModConfig(type, spec, container);
        container.addConfig(config);
        return config;
    }

    /** Every tick. True when the settings changed since the last time, by a command or on the disk. */
    public boolean tick() {
        if (!(getConfigData() instanceof SettingsText file)) return false;
        if (++ticks >= TICKS_PER_LOOK) {
            ticks = 0;
            file.look();
        }
        return file.takeChanged();
    }

    /** Takes in an edit from this very moment, so that a command does not undo it. True when there was one. */
    public boolean refresh() { return getConfigData() instanceof SettingsText file && file.refresh(); }

    /** Forge does this after opening the file and before closing it. */
    @Override
    public void save() {
        refresh();
        super.save();
    }

    @Override
    public ConfigFileTypeHandler getHandler() { return handler; }

    private final class Handler extends ConfigFileTypeHandler {

        @Override
        public Function<ModConfig, CommentedFileConfig> reader(Path folder) {
            return config -> SettingsText.open(folder.resolve(config.getFileName()),
                    FMLPaths.GAMEDIR.get().resolve(FMLConfig.defaultConfigPath()).resolve(config.getFileName()), spec);
        }

        @Override
        public void unload(Path folder, ModConfig config) {
            // Nothing to stop: nobody watches the file.
        }
    }
}
