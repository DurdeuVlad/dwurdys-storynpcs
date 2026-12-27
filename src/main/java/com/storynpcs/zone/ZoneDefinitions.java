package com.storynpcs.zone;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.skin.SkinPng;
import com.storynpcs.domain.skin.SkinStore;
import com.storynpcs.dungeon.DungeonBuildings;
import com.storynpcs.runtime.site.SiteFiles;
import com.storynpcs.history.FileHistory;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.DefinitionSchema;
import com.storynpcs.yaml.YamlDefinitionLoader;
import com.storynpcs.yaml.YamlDefinitionWriter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Puts the definitions and skins of a zone into the files of a world, and takes them out again. */
final class ZoneDefinitions {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    private final Path root;
    private final YamlDefinitionLoader loader;
    private final SkinStore skins;
    private final FileHistory history;

    /** @param root the definitions of the world */
    ZoneDefinitions(Path root, YamlDefinitionLoader loader, SkinStore skins, FileHistory history) {
        // The world folder of a server begins with a dot, buildings of dungeons and earlier versions have full paths.
        this.root = root.toAbsolutePath().normalize();
        this.loader = loader;
        this.skins = skins;
        this.history = history;
    }

    /** What is not in this world yet, by the file it belongs in. */
    Map<Path, byte[]> missing(ZoneContents contents) throws IOException {
        Map<Path, byte[]> files = new LinkedHashMap<>();
        for (ZoneContents.Definition one : contents.definitions()) {
            if (loader.getDefinitionFiles(one.type(), one.id()).isEmpty()) {
                files.put(root.resolve(one.type()).resolve(YamlDefinitionWriter.fileNameFor(one.id()) + ".yaml"),
                        one.text().getBytes(StandardCharsets.UTF_8));
            }
        }
        for (var skin : contents.skins().entrySet()) {
            NamespacedId id = skin.getKey();
            if (skins.fileOf(id).isEmpty()) {
                files.put(root.resolve("skins").resolve(id.getNamespace()).resolve(id.getPath() + ".png"), skin.getValue());
            }
        }
        for (var building : contents.buildings().entrySet()) {
            Path file = fileOf(building.getKey());
            if (!Files.exists(file) && building.getValue().length > 0) files.put(file, building.getValue());
        }
        for (var look : contents.looks().entrySet()) {
            Path file = fileOf(look.getKey());
            if (!Files.exists(file)) files.put(file, look.getValue());
        }
        for (Path file : files.keySet()) {
            if (!file.normalize().startsWith(root.normalize())) throw new IOException("not a file name: " + file);
        }
        return files;
    }

    private Path fileOf(ZoneContents.BuildingFile building) {
        return new DungeonBuildings(root, null).file(building.dungeon(), building.ending());
    }

    private Path fileOf(ZoneContents.LookFile look) { return new SiteFiles(root, null).file(look.site(), look.look()); }

    /** Whether the world has something else under one of the names in the zone. */
    boolean clashes(ZoneContents contents) {
        for (ZoneContents.Definition one : contents.definitions()) {
            List<Path> files = loader.getDefinitionFiles(one.type(), one.id());
            if (!files.isEmpty() && !isSame(files.get(0), one.text())) return true;
            if (files.isEmpty() && Files.exists(root.resolve(one.type())
                    .resolve(YamlDefinitionWriter.fileNameFor(one.id()) + ".yaml"))) return true;
        }
        for (var skin : contents.skins().entrySet()) {
            if (skins.fileOf(skin.getKey()).isPresent()
                    && !skins.read(skin.getKey()).filter(mine -> Arrays.equals(mine, skin.getValue())).isPresent()) {
                return true;
            }
        }
        for (var building : contents.buildings().entrySet()) {
            if (isAnother(fileOf(building.getKey()), building.getValue())) return true;
        }
        for (var look : contents.looks().entrySet()) {
            if (isAnother(fileOf(look.getKey()), look.getValue())) return true;
        }
        return false;
    }

    private static boolean isAnother(Path file, byte[] content) {
        try {
            return Files.exists(file) && !Arrays.equals(Files.readAllBytes(file), content);
        } catch (IOException unreadable) {
            return true;
        }
    }

    /** Comments and the order of the lines make no difference. */
    private static boolean isSame(Path file, String text) {
        try {
            return plain(YAML.readTree(Files.readString(file))).equals(plain(YAML.readTree(text)));
        } catch (IOException unreadable) {
            return false;
        }
    }

    private static JsonNode plain(JsonNode definition) {
        if (definition instanceof ObjectNode object) object.remove(DefinitionSchema.VERSION_FIELD);
        return definition;
    }

    /** Folders such as npcs stay, those within them go when nothing is left in them. */
    private void deleteEmptyFolders(Path folder) throws IOException {
        while (Files.isDirectory(folder) && folder.getNameCount() > root.normalize().getNameCount() + 1) {
            try (var content = Files.list(folder)) {
                if (content.findAny().isPresent()) return;
            }
            Files.delete(folder);
            folder = folder.getParent();
        }
    }

    /** Skins are shown to every player, so a broken one has to be found before. */
    static void checkSkins(ZoneContents contents) throws IOException {
        for (var skin : contents.skins().entrySet()) {
            var problem = SkinPng.problem(skin.getValue());
            if (problem.isPresent()) throw new IOException("skins/" + skin.getKey() + ": " + problem.get());
        }
    }

    /**
     * Writes the files, unless the definitions of the world would not work with them. They count
     * with the next reload.
     *
     * @return the paths below the definitions, or empty with the reasons in {@code result}
     */
    List<String> install(Map<Path, byte[]> files, String author, ValidationResult result) throws IOException {
        List<Path> written = new ArrayList<>();
        try (var who = history.by(author)) {
            boolean works = false;
            try {
                for (var file : files.entrySet()) {
                    PlacedZones.replace(file.getKey(), file.getValue());
                    written.add(file.getKey());
                }
                result.merge(new YamlDefinitionLoader(new DefinitionRegistry()).loadDirectory(root));
                works = result.isValid();
            } finally {
                if (!works) for (Path file : written) Files.deleteIfExists(file);
            }
            if (!works) return List.of();
            written.forEach(file -> history.after(file, false));
        }
        return written.stream().map(file -> root.relativize(file).toString().replace('\\', '/')).toList();
    }

    /**
     * Deletes files that {@link #install} wrote. If something else in the world needs one of them,
     * they all stay. Either way earlier versions are kept.
     *
     * @return whether they are gone
     */
    boolean uninstall(List<String> files, String author) throws IOException {
        Map<Path, byte[]> gone = new LinkedHashMap<>();
        try (var who = history.by(author)) {
            boolean works = false;
            try {
                for (String name : files) {
                    Path file = root.resolve(name).normalize();
                    if (!file.startsWith(root.normalize()) || !Files.isRegularFile(file)) continue;
                    history.before(file);
                    gone.put(file, Files.readAllBytes(file));
                    Files.delete(file);
                }
                // What was wrong before is not the zone's fault and must not keep it here.
                ValidationResult without = new YamlDefinitionLoader(new DefinitionRegistry()).loadDirectory(root);
                works = without.isValid();
                if (!works) StoryNpcs.LOGGER.warn("The files of the zone stay, others need them:\n{}", without.formatReport(10));
            } finally {
                if (!works) for (var file : gone.entrySet()) PlacedZones.replace(file.getKey(), file.getValue());
            }
            if (works) {
                gone.keySet().forEach(history::deleted);
                for (Path file : gone.keySet()) deleteEmptyFolders(file.getParent());
            }
            return works;
        }
    }
}
