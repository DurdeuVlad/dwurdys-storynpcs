package com.storynpcs.zone;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.domain.site.Look;
import com.storynpcs.dungeon.DungeonBuildings;
import com.storynpcs.runtime.site.SiteFiles;
import com.storynpcs.domain.schematic.SchematicParseException;
import com.storynpcs.domain.schematic.SchematicReader;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * A part of a world as one file: its blocks, its NPCs and everything they need.
 *
 * <pre>
 * zone.yaml                   see {@link ZoneManifest}
 * blocks.schem                the blocks, see {@link Schematic}
 * entities.nbt                animals, pictures, armor stands; may be missing
 * definitions/npcs/smith.yaml like the files in a world, positions counted from the zone's corner
 * definitions/dungeons/larkhill/crypt.schem and crypt.nbt   the building of a dungeon
 * definitions/sites/larkhill/mill/ruins.schem   how the place larkhill:mill looks when it is in ruins
 * skins/larkhill/smith.png    painted skins, by their id
 * </pre>
 *
 * @param files {@code definitions/} and {@code skins/}, by path
 */
public record ZoneFile(String name, ZoneManifest manifest, Schematic blocks, byte[] entities,
                       Map<String, byte[]> files) {

    public static final String MANIFEST = "zone.yaml";
    public static final String BLOCKS = "blocks.schem";
    public static final String ENTITIES = "entities.nbt";
    public static final String DEFINITIONS = "definitions/";
    static final String DUNGEONS = DEFINITIONS + "dungeons/";
    static final String SITES = DEFINITIONS + "sites/";
    public static final String SKINS = "skins/";

    private static final int MAX_FILES = 20_000;
    private static final long MAX_BYTES = 64L * 1024 * 1024;
    /** Folders below definitions/ and skins/, and nothing that could lead out of them. */
    private static final Pattern PATH = Pattern.compile("[A-Za-z0-9_@%. -]+(/[A-Za-z0-9_@%. -]+)*");
    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory()
            .disable(YAMLGenerator.Feature.WRITE_DOC_START_MARKER));

    public ZoneFile {
        entities = entities == null ? new byte[0] : entities;
        files = Collections.unmodifiableMap(new TreeMap<>(files));
    }

    /** Collects the parts of a zone and refuses more than a server should have to hold. */
    static final class Parts {
        private final Map<String, byte[]> parts = new TreeMap<>();
        private long bytes;

        static boolean isWanted(String path) {
            return PATH.matcher(path).matches() && !path.contains("..")
                    && (path.equals(MANIFEST) || path.equals(BLOCKS) || path.equals(ENTITIES)
                    || path.startsWith(DEFINITIONS) && (path.endsWith(".yaml") || path.endsWith(".yml") || isBuilding(path) || isLook(path))
                    || path.startsWith(SKINS) && path.endsWith(".png"));
        }

        /** The file of a dungeon's building, see {@link DungeonBuildings}. */
        static boolean isBuilding(String path) {
            return path.startsWith(DUNGEONS) && (path.endsWith(DungeonBuildings.BLOCKS) || path.endsWith(DungeonBuildings.ENTITIES));
        }

        /** The blocks of one look of a site, see {@link com.storynpcs.runtime.site.SiteFiles}. */
        static boolean isLook(String path) {
            if (!path.startsWith(SITES) || !path.endsWith(SiteFiles.ENDING)) return false;
            int slash = path.lastIndexOf('/');
            return slash > SITES.length() && Look.isKey(path.substring(slash + 1, path.length() - SiteFiles.ENDING.length()));
        }

        long room() { return MAX_BYTES - bytes; }

        void add(String path, byte[] content) throws IOException {
            bytes += content.length;
            if (bytes > MAX_BYTES || parts.size() >= MAX_FILES) throw new IOException("the zone is too large");
            parts.put(path, content);
        }
    }

    /** Puts a zone together from its parts. The message of the exception says which part is wrong. */
    static ZoneFile of(String name, Parts found) throws IOException {
        Map<String, byte[]> parts = new TreeMap<>(found.parts);
        byte[] manifestText = parts.remove(MANIFEST);
        if (manifestText == null) throw new IOException(MANIFEST + " is missing");
        byte[] blocks = parts.remove(BLOCKS);
        if (blocks == null) throw new IOException(BLOCKS + " is missing");
        byte[] entities = parts.remove(ENTITIES);
        ZoneManifest manifest;
        try {
            manifest = YAML.readValue(new String(manifestText, StandardCharsets.UTF_8), ZoneManifest.class);
        } catch (IOException e) {
            throw new IOException(MANIFEST + ": " + firstLine(e), e);
        }
        if (manifest == null) throw new IOException(MANIFEST + " is empty");
        Schematic schematic;
        try {
            schematic = SchematicReader.read(BLOCKS, blocks);
        } catch (SchematicParseException e) {
            throw new IOException(e.getMessage(), e);
        }
        if (manifest.ground() >= schematic.height()) {
            throw new IOException(MANIFEST + ": ground is higher than the zone");
        }
        return new ZoneFile(name, manifest, schematic, entities == null ? null
                : WorldCopy.currentEntities(entities, schematic.dataVersion()), parts);
    }

    /** Jackson puts the place of the mistake into further lines. */
    static String firstLine(Exception e) {
        String message = String.valueOf(e.getMessage());
        int end = message.indexOf('\n');
        return end < 0 ? message : message.substring(0, end);
    }

    static ZoneFile fromZip(String name, byte[] zip) throws IOException {
        Parts parts = new Parts();
        try (var in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            String root = null;
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                if (entry.isDirectory()) continue;
                String path = entry.getName().replace('\\', '/');
                if (path.startsWith("__MACOSX/")) continue;
                // Somebody who zips the folder instead of what is in it gets one folder around everything.
                if (root == null) {
                    int slash = path.indexOf('/');
                    String first = slash < 0 ? "" : path.substring(0, slash + 1);
                    root = first.equals(DEFINITIONS) || first.equals(SKINS) ? "" : first;
                }
                if (!path.startsWith(root)) continue;
                path = path.substring(root.length());
                if (!Parts.isWanted(path)) continue;
                byte[] content = in.readNBytes((int) Math.min(Integer.MAX_VALUE - 8L, parts.room() + 1));
                parts.add(path, content);
            }
        } catch (IllegalArgumentException badName) {
            throw new IOException("the zip file is damaged", badName);
        }
        return of(name, parts);
    }

    static byte[] toZip(ZoneManifest manifest, byte[] blocks, byte[] entities, Map<String, byte[]> files)
            throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new ZipOutputStream(bytes)) {
            JsonNode tree = YAML.valueToTree(manifest);
            put(out, MANIFEST, YAML.writeValueAsBytes(tree));
            put(out, BLOCKS, blocks);
            if (entities.length > 0) put(out, ENTITIES, entities);
            for (var file : new TreeMap<>(files).entrySet()) put(out, file.getKey(), file.getValue());
        }
        return bytes.toByteArray();
    }

    private static void put(ZipOutputStream out, String path, byte[] content) throws IOException {
        out.putNextEntry(new ZipEntry(path));
        out.write(content);
        out.closeEntry();
    }

    /** What to call it where people read it. */
    public String shownName() { return manifest.title().isEmpty() ? name : manifest.title(); }
}
