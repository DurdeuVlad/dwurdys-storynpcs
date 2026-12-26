package com.storynpcs.zone;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.storynpcs.StoryNpcs;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Stream;

/** The zones that stand in a world. Each has a file beside the definitions, and one with the land as it was. */
final class PlacedZones {

    private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    private final Path dir;
    private final Map<String, PlacedZone> zones = new TreeMap<>();

    PlacedZones(Path dir) {
        this.dir = dir;
        if (!Files.isDirectory(dir)) return;
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.filter(one -> one.toString().endsWith(".json")).sorted().toList()) {
                try {
                    PlacedZone zone = JSON.readValue(file.toFile(), PlacedZone.class);
                    if (!file.equals(fileOf(zone.name()))) throw new IOException("the file is not called " + zone.name());
                    zones.put(zone.name(), zone);
                } catch (IOException | RuntimeException e) {
                    StoryNpcs.LOGGER.error("The placed zone {} cannot be read and is left as it is: {}", file, e.toString());
                }
            }
        } catch (IOException e) {
            StoryNpcs.LOGGER.error("The placed zones in {} cannot be read: {}", dir, e.toString());
        }
    }

    Collection<PlacedZone> all() { return List.copyOf(zones.values()); }

    Optional<PlacedZone> get(String name) { return Optional.ofNullable(zones.get(name)); }

    private Path fileOf(String name) { return dir.resolve(name + ".json"); }

    /** What stood there before. */
    Path beforeOf(String name) { return dir.resolve(name + ".before.nbt"); }

    /** Also true for a file that could not be read: it must not be written over. */
    boolean isTaken(String name) { return zones.containsKey(name) || Files.exists(fileOf(name)); }

    void save(PlacedZone zone) throws IOException {
        replace(fileOf(zone.name()), JSON.writeValueAsBytes(zone));
        zones.put(zone.name(), zone);
    }

    void delete(PlacedZone zone) throws IOException {
        Files.deleteIfExists(fileOf(zone.name()));
        zones.remove(zone.name());
        Files.deleteIfExists(beforeOf(zone.name()));
    }

    /** Writes a file so that it is complete or not there at all. */
    static void replace(Path file, byte[] content) throws IOException {
        Files.createDirectories(file.getParent());
        Path unfinished = Files.createTempFile(file.getParent(), file.getFileName() + ".", ".tmp");
        try {
            Files.write(unfinished, content);
            try {
                Files.move(unfinished, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(unfinished, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(unfinished);
        }
    }
}
