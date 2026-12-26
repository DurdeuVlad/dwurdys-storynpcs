package com.storynpcs.domain.skin;

import com.storynpcs.domain.common.NamespacedId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * The painted skins of a world: PNG files in {@code storynpcs/definitions/skins}.
 * {@code <namespace>/<path>.png} is the skin {@code namespace:path}. A file put
 * straight into the folder by hand works too: {@code Old Guard.png} is
 * {@code storynpcs:old_guard}. Server thread only.
 */
public final class SkinStore {

    private static final Logger LOGGER = LoggerFactory.getLogger(SkinStore.class);

    private record Entry(Path file, FileTime changed, long length) {}

    private final Path root;
    private final com.storynpcs.history.FileHistory history;
    private Map<NamespacedId, Entry> skins = new TreeMap<>();

    public SkinStore(Path definitionsRoot) { this(definitionsRoot, null); }

    /** @param history keeps the skins that are painted over; null keeps none */
    public SkinStore(Path definitionsRoot, com.storynpcs.history.FileHistory history) {
        this.history = history;
        this.root = definitionsRoot.resolve("skins");
        refresh();
    }

    public List<NamespacedId> ids() { return List.copyOf(skins.keySet()); }

    /** Every picture in the folder. */
    public List<Path> files() { return skins.values().stream().map(Entry::file).toList(); }

    /** The file of a skin, if there is one. */
    public Optional<Path> fileOf(NamespacedId id) { return Optional.ofNullable(skins.get(id)).map(Entry::file); }

    /** Looks at the folder again. @return the skins that are new, changed or gone */
    public Set<NamespacedId> refresh() {
        Map<NamespacedId, Entry> found = new TreeMap<>();
        if (Files.isDirectory(root)) {
            try (Stream<Path> files = Files.walk(root)) {
                for (Path file : files.filter(Files::isRegularFile).sorted().toList()) add(found, file);
            } catch (IOException | java.io.UncheckedIOException e) {
                LOGGER.warn("Could not read the painted skins in {}: {}", root, e.getMessage());
                return Set.of();
            }
        }
        Set<NamespacedId> changed = new HashSet<>(skins.keySet());
        changed.addAll(found.keySet());
        changed.removeIf(id -> found.containsKey(id) && found.get(id).equals(skins.get(id)));
        skins = found;
        return changed;
    }

    private void add(Map<NamespacedId, Entry> found, Path file) throws IOException {
        String name = root.relativize(file).toString().replace('\\', '/').toLowerCase(Locale.ROOT).replace(' ', '_');
        if (!name.endsWith(".png")) return;
        name = name.substring(0, name.length() - 4);
        int slash = name.indexOf('/');
        try {
            NamespacedId id = slash < 0 ? NamespacedId.of(NamespacedId.DEFAULT_NAMESPACE, name)
                    : NamespacedId.of(name.substring(0, slash), name.substring(slash + 1));
            // A skin painted in the game wins over a loose file of the same name.
            if (slash >= 0 || !found.containsKey(id)) found.put(id, entry(file));
        } catch (IllegalArgumentException notAnId) {
            LOGGER.warn("Skin {} is left out: use only letters a to z, digits, - and _ in its name", file);
        }
    }

    private static Entry entry(Path file) throws IOException {
        return new Entry(file, Files.getLastModifiedTime(file), Files.size(file));
    }

    /** The picture, or empty when there is none that can be used. */
    public Optional<byte[]> read(NamespacedId id) {
        Entry entry = skins.get(id);
        if (entry == null || entry.length() > SkinPng.MAX_BYTES) return Optional.empty();
        try {
            byte[] picture = Files.readAllBytes(entry.file());
            Optional<String> problem = SkinPng.problem(picture);
            if (problem.isEmpty()) return Optional.of(picture);
            LOGGER.warn("Skin {} cannot be shown: {}", entry.file(), problem.get());
        } catch (IOException e) {
            LOGGER.warn("Skin {} cannot be read: {}", entry.file(), e.getMessage());
        }
        return Optional.empty();
    }

    /** Saves a skin; the old one stays complete until the new one is. */
    public void write(NamespacedId id, byte[] picture) throws IOException {
        Path file = root.resolve(id.getNamespace()).resolve(id.getPath() + ".png").normalize();
        if (!file.startsWith(root.normalize())) throw new IOException("Not a file name: " + id);
        Files.createDirectories(file.getParent());
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.write(temporary, picture);
            if (history != null) history.before(file);
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            if (history != null) history.after(file, false);
        } finally {
            Files.deleteIfExists(temporary);
        }
        Map<NamespacedId, Entry> next = new TreeMap<>(skins);
        next.put(id, entry(file));
        skins = next;
    }
}
