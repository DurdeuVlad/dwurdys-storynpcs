package com.storynpcs.migration.cnpc;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.GZIPInputStream;

/**
 * Finds the files of CustomNPCs in a folder: the {@code customnpcs} folder of a
 * world, a copy of it, or single files that somebody shared. Nothing is changed
 * in it.
 */
public final class CnpcFolder {

    private static final long MAX_FILE_BYTES = 16L * 1024 * 1024;

    /** Files that are not text, and the family of what they hold. */
    private static final Map<String, String> BINARY = Map.of("factions.dat", "factions", "bank.dat", "banks",
            "transport.dat", "transport", "recipes.dat", "recipes");

    static final String SHARED_SCRIPTS = "script_files";
    static final String GLOBAL_SCRIPTS = "global_scripts";
    /** What scripts have saved about the world. */
    private static final String WORLD_DATA = "scripts/world_data.json";

    private CnpcFolder() {}

    /** Folder of CustomNPCs to path to SNBT text; empty when there is none of its files. */
    public static Map<String, Map<String, String>> read(Path root) throws IOException {
        Map<String, Map<String, String>> files = new TreeMap<>();
        List<Path> found;
        try (var walk = Files.walk(root, 8)) {
            found = walk.filter(Files::isRegularFile).sorted().toList();
        }
        for (Path file : found) {
            String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
            String path = root.relativize(file).toString().replace('\\', '/');
            if (path.matches("(?i)(.*/)?scripts/.+")) {
                String family = name.equals("player_scripts.json") || name.equals("forge_scripts.json")
                        || name.equals("npcs_scripts.json") ? GLOBAL_SCRIPTS
                        : name.endsWith(".js") ? SHARED_SCRIPTS : null;
                if (family != null && Files.size(file) <= MAX_FILE_BYTES) {
                    files.computeIfAbsent(family, f -> new TreeMap<>()).put(path, text(file));
                }
            } else if (name.endsWith(".json")) {
                String text = Files.size(file) > MAX_FILE_BYTES ? "" : text(file);
                String family = family(path, text);
                if (family != null) files.computeIfAbsent(family, f -> new TreeMap<>()).put(path, text);
            } else if (BINARY.containsKey(name)) {
                files.computeIfAbsent(BINARY.get(name), f -> new TreeMap<>()).put(path, binary(file));
            }
        }
        return files;
    }

    /** What was saved about players: path to SNBT text. */
    static Map<String, String> players(Path root) throws IOException {
        Map<String, String> players = new TreeMap<>();
        try (var walk = Files.walk(root, 8)) {
            for (Path file : walk.filter(CnpcImport::isPlayerFile).filter(file -> file.toString().endsWith(".json"))
                    .toList()) {
                if (Files.size(file) <= MAX_FILE_BYTES) {
                    players.put(root.relativize(file).toString().replace('\\', '/'), text(file));
                }
            }
        }
        return players;
    }

    /** What scripts have saved about the world, or something empty. */
    static CompoundTag worldData(Path root) throws IOException {
        Path file = root.resolve(WORLD_DATA);
        if (!Files.isRegularFile(file) || Files.size(file) > MAX_FILE_BYTES) return new CompoundTag();
        try {
            return CnpcNbt.scriptData(net.minecraft.nbt.TagParser.parseTag(text(file)));
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException damaged) {
            return new CompoundTag();
        }
    }

    private static String text(Path file) throws IOException {
        // Old worlds have files in the encoding of the computer that wrote them; a wrong letter beats no import.
        String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    private static String binary(Path file) {
        try (var in = new DataInputStream(new GZIPInputStream(Files.newInputStream(file)))) {
            CompoundTag tag = NbtIo.read(in, new NbtAccounter(MAX_FILE_BYTES * 4));
            return tag.toString();
        } catch (IOException | RuntimeException damaged) {
            return ""; // reported as a file that cannot be read
        }
    }

    /** What kind of file it is, or null when CustomNPCs did not write it. */
    static String family(String path, String text) {
        if (("/" + path).matches("(?i).*/(playerdata|linkednpcs|scripts|recipes)/.*")) return null;
        if (has(text, "DialogText") && has(text, "DialogTitle")) return "dialogs";
        if (has(text, "CompleterNpc") || has(text, "QuestCompletion")) return "quests";
        if (has(text, "NpcJob") || text.contains("\"customnpcs:customnpc") || text.contains("\"customnpcs:npc")) {
            return "clones";
        }
        if (has(text, "TraderSold")) return "markets";
        // A damaged file still has its folder to go by.
        String folders = "/" + path.toLowerCase(Locale.ROOT);
        for (String family : List.of("clones", "dialogs", "quests", "markets")) {
            if (folders.contains("/" + family + "/")) return family;
        }
        return null;
    }

    private static boolean has(String text, String key) {
        return text.contains("\"" + key + "\"") || text.contains(key + ":");
    }

    static String baseName(String path) {
        return path.substring(path.lastIndexOf('/') + 1).replaceFirst("\\.[A-Za-z]+$", "");
    }
}
