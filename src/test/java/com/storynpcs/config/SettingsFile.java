package com.storynpcs.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.toml.TomlFormat;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Opens a real storynpcs-server.toml for {@link ServerSettings}, which only the running game does otherwise. */
public final class SettingsFile implements AutoCloseable {

    private final Path path;
    private final SettingsText opened;

    public SettingsFile(Path directory) {
        if (FMLPaths.GAMEDIR.get() == null) FMLPaths.loadAbsolutePaths(Path.of("build/test-game").toAbsolutePath());
        path = directory.resolve("storynpcs-server.toml");
        opened = SettingsText.open(path, directory.resolve("from-pack.toml"), ServerSettings.SPEC);
        ServerSettings.SPEC.setConfig(opened);
    }

    /** What is on the disk now. */
    public CommentedConfig read() throws IOException {
        return TomlFormat.instance().createParser().parse(Files.readString(path));
    }

    /** As if somebody saved the file in an editor. */
    public void edit(String name, Object value) {
        try {
            CommentedConfig text = read();
            text.set(name, value);
            Files.writeString(path, TomlFormat.instance().createWriter().writeToString(text));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        opened.refresh();
    }

    @Override
    public void close() { ServerSettings.SPEC.setConfig(null); }
}
