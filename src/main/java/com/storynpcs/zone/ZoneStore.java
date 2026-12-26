package com.storynpcs.zone;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The zones there are. Those of the server are {@code config/storynpcs/zones/<name>.zip}, or a
 * folder of that name with the same files in it. The mod and data packs bring theirs in
 * {@code data/<namespace>/zones/<name>/}; one of the server with the same name wins.
 */
public final class ZoneStore {

    private static final String DIR = "zones";
    private static final Pattern NAME = Pattern.compile("[a-z0-9_-]{1,64}");
    private static final long MAX_FILE_BYTES = 64L * 1024 * 1024;

    private final Path dir;

    public ZoneStore(Path dir) { this.dir = dir; }

    public static ZoneStore ofServer() {
        return new ZoneStore(FMLPaths.CONFIGDIR.get().resolve("storynpcs").resolve(DIR));
    }

    public static boolean isName(String name) { return NAME.matcher(name).matches(); }

    /** @param server for the zones of the mod and of data packs; null leaves them out */
    public List<String> list(MinecraftServer server) {
        TreeSet<String> names = new TreeSet<>();
        if (server != null) {
            for (ResourceLocation id : server.getResourceManager()
                    .listResources(DIR, one -> one.getPath().endsWith("/" + ZoneFile.MANIFEST)).keySet()) {
                String path = id.getPath();
                String name = path.substring(DIR.length() + 1, path.length() - ZoneFile.MANIFEST.length() - 1);
                if (isName(name)) names.add(name);
            }
        }
        if (Files.isDirectory(dir)) {
            try (Stream<Path> files = Files.list(dir)) {
                files.forEach(file -> {
                    String name = file.getFileName().toString();
                    if (name.endsWith(".zip")) name = name.substring(0, name.length() - 4);
                    else if (!Files.isRegularFile(file.resolve(ZoneFile.MANIFEST))) return;
                    if (isName(name)) names.add(name);
                });
            } catch (IOException unreadable) {
                com.storynpcs.StoryNpcs.LOGGER.warn("The zones in {} cannot be listed: {}", dir, unreadable.toString());
            }
        }
        return List.copyOf(names);
    }

    /** The file that a zone of the server is saved in. */
    public Path fileOf(String name) { return dir.resolve(name + ".zip"); }

    /** Whether the server has a zone of its own with this name. */
    public boolean hasOwn(String name) {
        return Files.exists(fileOf(name)) || Files.exists(dir.resolve(name));
    }

    /** @return empty when there is no zone of that name */
    public Optional<ZoneFile> load(MinecraftServer server, String name) throws IOException {
        if (!isName(name)) return Optional.empty();
        Path zip = fileOf(name);
        if (Files.isRegularFile(zip)) {
            try (InputStream in = Files.newInputStream(zip)) {
                byte[] bytes = in.readNBytes((int) MAX_FILE_BYTES + 1);
                if (bytes.length > MAX_FILE_BYTES) throw new IOException("the file is too large");
                return Optional.of(ZoneFile.fromZip(name, bytes));
            }
        }
        Path folder = dir.resolve(name);
        if (Files.isRegularFile(folder.resolve(ZoneFile.MANIFEST))) return Optional.of(fromFolder(name, folder));
        return server == null ? Optional.empty() : fromPacks(server, name);
    }

    static ZoneFile fromFolder(String name, Path folder) throws IOException {
        ZoneFile.Parts parts = new ZoneFile.Parts();
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path file : files.filter(one -> Files.isRegularFile(one, LinkOption.NOFOLLOW_LINKS)).sorted().toList()) {
                String path = folder.relativize(file).toString().replace('\\', '/');
                if (!ZoneFile.Parts.isWanted(path)) continue;
                try (InputStream in = Files.newInputStream(file)) {
                    parts.add(path, in.readNBytes((int) parts.room() + 1));
                }
            }
        }
        return ZoneFile.of(name, parts);
    }

    private static Optional<ZoneFile> fromPacks(MinecraftServer server, String name) throws IOException {
        String folder = DIR + "/" + name + "/";
        Map<ResourceLocation, Resource> found = server.getResourceManager()
                .listResources(DIR + "/" + name, id -> id.getPath().startsWith(folder));
        Optional<String> namespace = found.keySet().stream()
                .filter(id -> id.getPath().equals(folder + ZoneFile.MANIFEST))
                .map(ResourceLocation::getNamespace).sorted().findFirst();
        if (namespace.isEmpty()) return Optional.empty();
        ZoneFile.Parts parts = new ZoneFile.Parts();
        for (var entry : found.entrySet()) {
            String path = entry.getKey().getPath().substring(folder.length());
            if (!entry.getKey().getNamespace().equals(namespace.get()) || !ZoneFile.Parts.isWanted(path)) continue;
            try (InputStream in = entry.getValue().open()) {
                parts.add(path, in.readNBytes((int) parts.room() + 1));
            }
        }
        return Optional.of(ZoneFile.of(name, parts));
    }

    /** Saves a zone of the server; an old one of that name stays complete until the new one is. */
    public Path write(String name, byte[] zip) throws IOException {
        if (!isName(name)) throw new IOException("not a name for a zone: " + name);
        Files.createDirectories(dir);
        Path unfinished = Files.createTempFile(dir, name + ".", ".tmp");
        try {
            Files.write(unfinished, zip);
            try {
                Files.move(unfinished, fileOf(name), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(unfinished, fileOf(name), StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(unfinished);
        }
        return fileOf(name);
    }
}
