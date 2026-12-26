package com.storynpcs.migration.cnpc;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.chunk.storage.RegionFileVersion;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Finds what a mod left in the files of a world. Minecraft forgets things of a
 * mod that is gone as soon as their chunk loads, so they are read from the files
 * and not from the running game. The files are only read.
 */
final class CnpcWorldFiles {

    private static final byte[] MARK = "customnpcs:".getBytes(StandardCharsets.US_ASCII);
    private static final int SECTOR = 4096;
    private static final int CHUNKS = 1024;
    private static final int EXTERNAL = 128;
    private static final long MAX_CHUNK_BYTES = 256L * 1024 * 1024;

    /** Takes what it needs out of one chunk. */
    interface Finder<T> {
        void find(String dimension, CompoundTag chunk, List<T> found);
    }

    private CnpcWorldFiles() {}

    /** @param folder "entities" or "region", which every dimension has */
    static <T> List<T> read(Path world, String folder, Finder<T> finder) throws IOException {
        record Region(String dimension, Path file) {}
        List<Region> regions = new ArrayList<>();
        for (Map.Entry<Path, String> files : folders(world, folder).entrySet()) {
            try (var all = Files.list(files.getKey())) {
                all.filter(file -> file.getFileName().toString().endsWith(".mca")).sorted()
                        .forEach(file -> regions.add(new Region(files.getValue(), file)));
            }
        }
        try {
            return regions.parallelStream().flatMap(region -> {
                List<T> found = new ArrayList<>();
                try {
                    chunks(region.file(), chunk -> finder.find(region.dimension(), chunk, found));
                } catch (IOException unreadable) {
                    throw new UncheckedIOException(region.file().getFileName() + ": " + unreadable.getMessage(),
                            unreadable);
                }
                return found.stream();
            }).toList();
        } catch (UncheckedIOException unreadable) {
            throw unreadable.getCause();
        }
    }

    private static Map<Path, String> folders(Path world, String folder) throws IOException {
        Map<Path, String> folders = new LinkedHashMap<>();
        Map.of("", "minecraft:overworld", "DIM-1/", "minecraft:the_nether", "DIM1/", "minecraft:the_end").forEach((path, dimension) -> {
                    Path files = world.resolve(path + folder);
                    if (Files.isDirectory(files)) folders.put(files, dimension);
                });
        Path others = world.resolve("dimensions");
        if (Files.isDirectory(others)) {
            try (var walk = Files.walk(others, 8)) {
                walk.filter(path -> path.getFileName().toString().equals(folder) && Files.isDirectory(path))
                        .forEach(path -> {
                            Path dimension = others.relativize(path.getParent());
                            if (dimension.getNameCount() > 1) {
                                folders.put(path, dimension.getName(0) + ":" + dimension.subpath(1,
                                        dimension.getNameCount()).toString().replace('\\', '/'));
                            }
                        });
            }
        }
        return folders;
    }

    /**
     * The chunks of a region file that name CustomNPCs. A chunk that is damaged
     * is passed over, as Minecraft does.
     */
    private static void chunks(Path file, Consumer<CompoundTag> found) throws IOException {
        byte[] region = Files.readAllBytes(file);
        if (region.length < 2 * SECTOR) return;
        ByteBuffer data = ByteBuffer.wrap(region);
        for (int i = 0; i < CHUNKS; i++) {
            int location = data.getInt(i * 4);
            long start = (location >>> 8) * (long) SECTOR;
            if (location == 0 || start < 2 * SECTOR || start + 5 > region.length) continue;
            int length = data.getInt((int) start);
            int version = region[(int) start + 4] & 0xFF;
            try {
                InputStream saved;
                if ((version & EXTERNAL) != 0) {
                    saved = Files.newInputStream(external(file, i));
                } else if (length > 1 && start + 4 + length <= region.length) {
                    saved = new ByteArrayInputStream(region, (int) start + 5, length - 1);
                } else {
                    continue;
                }
                byte[] chunk;
                try (saved) {
                    RegionFileVersion compression = RegionFileVersion.fromId(version & ~EXTERNAL);
                    if (compression == null) continue;
                    try (InputStream plain = compression.wrap(saved)) {
                        chunk = plain.readAllBytes();
                    }
                }
                if (!contains(chunk)) continue;
                found.accept(NbtIo.read(new DataInputStream(new ByteArrayInputStream(chunk)),
                        NbtAccounter.create(MAX_CHUNK_BYTES)));
            } catch (IOException | RuntimeException damaged) {
                org.slf4j.LoggerFactory.getLogger(CnpcWorldFiles.class)
                        .warn("Chunk {} of {} cannot be read: {}", i, file, damaged.getMessage());
            }
        }
    }

    /** A very large chunk lies in a file of its own beside the region. */
    private static Path external(Path region, int chunk) {
        String[] name = region.getFileName().toString().split("\\.");
        int x = Integer.parseInt(name[1]) * 32 + chunk % 32;
        int z = Integer.parseInt(name[2]) * 32 + chunk / 32;
        return region.resolveSibling("c." + x + "." + z + ".mcc");
    }

    /** Most chunks have nothing of it, and searching the bytes is far quicker than reading them as NBT. */
    private static boolean contains(byte[] chunk) {
        search:
        for (int i = 0; i <= chunk.length - MARK.length; i++) {
            for (int k = 0; k < MARK.length; k++) {
                if (chunk[i + k] != MARK[k]) continue search;
            }
            return true;
        }
        return false;
    }
}
