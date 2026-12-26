package com.storynpcs.migration.cnpc;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
        return CnpcWorldFiles.read(world, "entities", (dimension, chunk, found) ->
                collect(dimension, chunk.getList("Entities", Tag.TAG_COMPOUND), found));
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
}
