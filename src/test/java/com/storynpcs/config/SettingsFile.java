package com.storynpcs.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.toml.TomlFormat;
import com.electronwill.nightconfig.toml.TomlParser;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.IConfigSpec;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforgespi.language.IModInfo;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.locks.ReentrantLock;

/** Opens a real storynpcs-server.toml for {@link ServerSettings}, which only the running game does otherwise. */
public final class SettingsFile implements AutoCloseable {

    private final Path path;
    private final CommentedConfig loaded = TomlFormat.newConfig();

    public SettingsFile(Path directory) {
        if (FMLPaths.GAMEDIR.get() == null) FMLPaths.loadAbsolutePaths(Path.of("build/test-game").toAbsolutePath());
        path = directory.resolve("storynpcs-server.toml");
        try {
            if (Files.exists(path)) loaded.putAll(read());
            ServerSettings.SPEC.correct(loaded);
            // The game keeps these constructors to itself.
            var container = new ModContainer((IModInfo) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[] {IModInfo.class}, (proxy, method, args) ->
                            method.getName().equals("getModId") ? "storynpcs" : null)) {
                @Override public IEventBus getEventBus() { return null; }
            };
            var config = ModConfig.class.getDeclaredConstructors()[0];
            config.setAccessible(true);
            var opened = Class.forName("net.neoforged.fml.config.LoadedConfig").getDeclaredConstructors()[0];
            opened.setAccessible(true);
            ServerSettings.SPEC.acceptConfig((IConfigSpec.ILoadedConfig) opened.newInstance(loaded, path,
                    config.newInstance(ModConfig.Type.SERVER, ServerSettings.SPEC, container,
                            path.getFileName().toString(), new ReentrantLock())));
            ServerSettings.save();
        } catch (ReflectiveOperationException | IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** What is on the disk now. */
    public CommentedConfig read() throws IOException {
        try (var in = Files.newBufferedReader(path)) {
            return new TomlParser().parse(in);
        }
    }

    /** As if somebody saved the file in an editor. */
    public void edit(String name, Object value) {
        loaded.set(name, value);
        ServerSettings.SPEC.afterReload();
    }

    @Override
    public void close() { ServerSettings.SPEC.acceptConfig(null); }
}
