package net.neoforged.fml.loading;

import java.nio.file.Path;

public enum FMLPaths {
    CONFIGDIR;

    private static Path config = Path.of("config");

    public static void setConfig(Path path) { config = path; }

    public Path get() { return config; }
}
