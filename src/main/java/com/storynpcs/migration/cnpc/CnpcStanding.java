package com.storynpcs.migration.cnpc;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * An NPC of CustomNPCs that stands in the world.
 *
 * <p>Minecraft forgets entities of a mod that is gone as soon as their chunk
 * loads, so they are read from the files of the world and not from the running
 * game. The files are only read.
 *
 * @param entity all that was saved about it, as in a clone file, and its position
 */
public record CnpcStanding(String dimension, CompoundTag entity) {

    private static final byte[] MARK = "customnpcs:".getBytes(StandardCharsets.US_ASCII);
    private static final int SECTOR = 4096;
    private static final int CHUNKS = 1024;
    private static final int EXTERNAL = 128;
    private static final long MAX_CHUNK_BYTES = 256L * 1024 * 1024;
    /** Mobs of CustomNPCs that are no NPCs: shots, seats and dropped things. */
    private static final String NPC_FIELD = "NpcJob";

    public UUID uuid() {
        return entity.hasUUID("UUID") ? entity.getUUID("UUID")
                : UUID.nameUUIDFromBytes((dimension + entity.get("Pos")).getBytes(StandardCharsets.UTF_8));
    }

    public double x() { return position(0); }
    public double y() { return position(1); }
    public double z() { return position(2); }

    private double position(int axis) {
        ListTag pos = entity.getList("Pos", Tag.TAG_DOUBLE);
        double now = pos.getDouble(axis);
        int[] home = entity.getIntArray("StartPosNew");
        if (home.length != 3) return now;
        // One that wanders or fights when the world was saved belongs to its post.
        double[] post = {home[0] + 0.5, home[1], home[2] + 0.5};
        double away = 0;
        for (int i = 0; i < 3; i++) away = Math.max(away, Math.abs(pos.getDouble(i) - post[i]));
        return away > 1.5 ? post[axis] : now;
    }

    /** Which way it looks. */
    public float yaw() {
        return entity.contains("Orientation", Tag.TAG_ANY_NUMERIC) ? entity.getFloat("Orientation")
                : entity.getList("Rotation", Tag.TAG_FLOAT).getFloat(0);
    }

    /** What its scripts have saved about it. */
    public CompoundTag memory() {
        String key = entity.contains("NeoForgeData") ? "NeoForgeData" : "ForgeData";
        return CnpcNbt.scriptData(entity.getCompound(key).getCompound("CNPCStoredData"));
    }

    /** "world/overworld 12 64 -30": what stands for the file name in the report. */
    String place() {
        return "world/" + dimension.replaceFirst("^minecraft:", "") + " " + (int) Math.floor(x()) + " "
                + (int) Math.floor(y()) + " " + (int) Math.floor(z());
    }

    /**
     * Those that are the same character, under the place of the first of them.
     * A village of forty equal guards needs one definition.
     */
    public static Map<String, List<CnpcStanding>> byCharacter(List<CnpcStanding> npcs) {
        Map<CompoundTag, List<CnpcStanding>> same = new LinkedHashMap<>();
        npcs.stream().sorted(Comparator.comparing(CnpcStanding::dimension).thenComparing(CnpcStanding::x)
                        .thenComparing(CnpcStanding::z).thenComparing(CnpcStanding::y).thenComparing(CnpcStanding::uuid))
                .forEach(npc -> same.computeIfAbsent(CnpcNpcs.character(npc.entity()), c -> new ArrayList<>()).add(npc));
        Map<String, List<CnpcStanding>> named = new LinkedHashMap<>();
        same.values().forEach(group -> {
            String place = group.getFirst().place();
            for (int n = 2; named.containsKey(place); n++) place = group.getFirst().place() + " no. " + n;
            named.put(place, List.copyOf(group));
        });
        return named;
    }

    /** What it is, as text for the translator. */
    public String character() {
        return CnpcNpcs.character(entity).toString();
    }

    // ---- reading a world ----

    /** All of them in a world folder, or in a folder with copies of its {@code entities} folders. */
    public static List<CnpcStanding> read(Path world) throws IOException {
        record Region(String dimension, Path file) {}
        List<Region> regions = new ArrayList<>();
        for (Map.Entry<Path, String> folder : entityFolders(world).entrySet()) {
            try (var files = Files.list(folder.getKey())) {
                files.filter(file -> file.getFileName().toString().endsWith(".mca")).sorted()
                        .forEach(file -> regions.add(new Region(folder.getValue(), file)));
            }
        }
        try {
            return regions.parallelStream().flatMap(region -> {
                List<CnpcStanding> found = new ArrayList<>();
                try {
                    chunks(region.file(), chunk -> collect(region.dimension(),
                            chunk.getList("Entities", Tag.TAG_COMPOUND), found));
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

    private static Map<Path, String> entityFolders(Path world) throws IOException {
        Map<Path, String> folders = new LinkedHashMap<>();
        Map.of("entities", "minecraft:overworld", "DIM-1/entities", "minecraft:the_nether",
                "DIM1/entities", "minecraft:the_end").forEach((path, dimension) -> {
                    if (Files.isDirectory(world.resolve(path))) folders.put(world.resolve(path), dimension);
                });
        Path others = world.resolve("dimensions");
        if (Files.isDirectory(others)) {
            try (var walk = Files.walk(others, 8)) {
                walk.filter(path -> path.getFileName().toString().equals("entities") && Files.isDirectory(path))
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

    private static void collect(String dimension, ListTag entities, List<CnpcStanding> found) {
        for (CompoundTag entity : CnpcNbt.compounds(entities)) {
            if (entity.getString("id").startsWith("customnpcs:") && entity.contains(NPC_FIELD)) {
                CompoundTag alone = entity.copy();
                alone.remove("Passengers");
                found.add(new CnpcStanding(dimension, alone));
            }
            collect(dimension, entity.getList("Passengers", Tag.TAG_COMPOUND), found);
        }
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
                org.slf4j.LoggerFactory.getLogger(CnpcStanding.class)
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

    /** Most chunks have no such NPC, and searching the bytes is far quicker than reading them as NBT. */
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
