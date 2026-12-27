package com.storynpcs.runtime.site;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.domain.schematic.SchematicParseException;
import com.storynpcs.domain.schematic.SchematicReader;
import com.storynpcs.domain.schematic.SchematicWriter;
import com.storynpcs.domain.site.Look;
import com.storynpcs.history.FileHistory;
import net.minecraft.SharedConstants;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.stream.Stream;

/** The blocks of looks, beside their definitions: {@code sites/<namespace>/<path>/<look>.schem}. */
public final class SiteFiles {

    public static final String ENDING = ".schem";

    private final Path root;
    private final @Nullable FileHistory history;

    /** @param history keeps the looks that are saved over; null keeps none */
    public SiteFiles(Path definitionsRoot, @Nullable FileHistory history) {
        this.root = definitionsRoot.resolve("sites").toAbsolutePath().normalize();
        this.history = history;
    }

    public Path file(NamespacedId site, String look) {
        Path file = root.resolve(site.getNamespace()).resolve(site.getPath()).resolve(look + ENDING).normalize();
        if (!Look.isKey(look) || !file.startsWith(root)) throw new IllegalArgumentException("Not a look: " + site + " " + look);
        return file;
    }

    public boolean has(NamespacedId site, String look) { return Look.isKey(look) && Files.isRegularFile(file(site, look)); }

    /** Every look, for the history. */
    public List<Path> files() {
        if (!Files.isDirectory(root)) return List.of();
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(file -> file.toString().endsWith(ENDING) && Files.isRegularFile(file)).toList();
        } catch (IOException | java.io.UncheckedIOException e) {
            return List.of();
        }
    }

    public Schematic read(NamespacedId site, String look) throws IOException {
        Path file = file(site, look);
        try {
            return SchematicReader.read(file.getFileName().toString(), Files.readAllBytes(file));
        } catch (SchematicParseException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    public void write(NamespacedId site, String look, Schematic blocks) throws IOException {
        write(file(site, look), SchematicWriter.toBytes(blocks, SharedConstants.getCurrentVersion().getDataVersion().getVersion()));
    }

    /** As it is in a zone or in the history. */
    public void write(Path file, byte[] bytes) throws IOException {
        Files.createDirectories(file.getParent());
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.write(temporary, bytes);
            if (history != null) history.before(file);
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            if (history != null) history.after(file, false);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public void delete(NamespacedId site, String look) throws IOException {
        Path file = file(site, look);
        if (!Files.exists(file)) return;
        if (history != null) history.before(file);
        Files.delete(file);
        if (history != null) history.deleted(file);
    }
}
