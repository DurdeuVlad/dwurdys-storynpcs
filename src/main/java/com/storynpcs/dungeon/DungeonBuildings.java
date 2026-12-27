package com.storynpcs.dungeon;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.domain.schematic.SchematicReader;
import com.storynpcs.domain.schematic.SchematicWriter;
import com.storynpcs.history.FileHistory;
import com.storynpcs.zone.WorldCopy;
import net.minecraft.SharedConstants;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * The buildings of the dungeons, beside their definitions: {@code dungeons/<namespace>/<path>.schem} has
 * the blocks and {@code .nbt} who and what stands around in it.
 */
public final class DungeonBuildings {

    public static final String BLOCKS = ".schem";
    public static final String ENTITIES = ".nbt";

    private final Path root;
    private final @Nullable FileHistory history;

    /** @param history keeps the buildings that are saved over; null keeps none */
    public DungeonBuildings(Path definitionsRoot, @Nullable FileHistory history) {
        this.root = definitionsRoot.resolve("dungeons").toAbsolutePath().normalize();
        this.history = history;
    }

    public Path file(NamespacedId id, String ending) {
        Path file = root.resolve(id.getNamespace()).resolve(id.getPath() + ending).normalize();
        if (!file.startsWith(root)) throw new IllegalArgumentException("Not a file name: " + id);
        return file;
    }

    public boolean has(NamespacedId id) { return Files.isRegularFile(file(id, BLOCKS)); }

    /** Every file of a building, for the history. */
    public List<Path> files() {
        if (!Files.isDirectory(root)) return List.of();
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(Files::isRegularFile).filter(file ->
                    file.toString().endsWith(BLOCKS) || file.toString().endsWith(ENTITIES)).toList();
        } catch (IOException | java.io.UncheckedIOException e) {
            return List.of();
        }
    }

    /** Takes a moment, so not on the server thread. */
    public Building read(NamespacedId id) throws IOException {
        Path blocks = file(id, BLOCKS), entities = file(id, ENTITIES);
        try {
            Schematic schematic = SchematicReader.read(blocks.getFileName().toString(), Files.readAllBytes(blocks));
            return new Building(schematic, Files.isRegularFile(entities)
                    ? WorldCopy.currentEntities(Files.readAllBytes(entities), schematic.dataVersion()) : new byte[0]);
        } catch (com.storynpcs.domain.schematic.SchematicParseException e) {
            throw new IOException("The building " + blocks.getFileName() + " cannot be read: " + e.getMessage(), e);
        }
    }

    public void write(NamespacedId id, Building building) throws IOException {
        int version = SharedConstants.getCurrentVersion().getDataVersion().getVersion();
        // First who stands in it: without them the blocks still make a dungeon.
        write(file(id, ENTITIES), building.entities());
        write(file(id, BLOCKS), SchematicWriter.toBytes(building.blocks(), version));
    }

    /** As they are in a zone or in the history. */
    public void write(Path file, byte[] bytes) throws IOException {
        if (bytes.length == 0) {
            delete(file);
            return;
        }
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

    public void delete(NamespacedId id) throws IOException {
        for (Path file : List.of(file(id, BLOCKS), file(id, ENTITIES))) delete(file);
    }

    private void delete(Path file) throws IOException {
        if (!Files.exists(file)) return;
        if (history != null) history.before(file);
        Files.delete(file);
        if (history != null) history.deleted(file);
    }

    /** Buildings that no definition names any more. */
    List<Path> without(java.util.function.Predicate<NamespacedId> isKnown) {
        List<Path> left = new ArrayList<>();
        for (Path file : files()) {
            String name = root.relativize(file).toString().replace('\\', '/');
            int slash = name.indexOf('/');
            if (slash < 0) continue;
            if (NamespacedId.parse(name.substring(0, slash) + ":" + name.substring(slash + 1, name.lastIndexOf('.')))
                    .filter(isKnown).isEmpty()) left.add(file);
        }
        return left;
    }
}
