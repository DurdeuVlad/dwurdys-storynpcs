package com.storynpcs.migration.cnpc;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Keeps the NPCs of a world whose CustomNPCs was removed. Minecraft deletes them
 * for good when their part of the world loads for the first time without the mod,
 * which is before anybody can type a command. So they are copied into a file
 * while the server starts.
 */
public final class CnpcRescue {

    /** Written while CustomNPCs is back: the next start without it has to look again. */
    private static final String LOOK_AGAIN = "lookAgain";

    private final Path world;
    private final Path file;

    public CnpcRescue(Path world) {
        this.world = world;
        this.file = world.resolve("storynpcs").resolve("import-cache").resolve("customnpcs-npcs.dat");
    }

    /**
     * To be called before the world loads.
     *
     * @return how many NPCs of a removed CustomNPCs are kept
     */
    public int beforeWorldLoads(boolean modInstalled) throws IOException {
        if (!Files.isDirectory(world.resolve("customnpcs"))) return 0;
        CompoundTag kept = Files.exists(file) ? NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()) : null;
        if (modInstalled) {
            if (kept != null && !kept.getBoolean(LOOK_AGAIN)) {
                kept.putBoolean(LOOK_AGAIN, true);
                write(kept);
            }
            return 0;
        }
        if (kept != null && !kept.getBoolean(LOOK_AGAIN)) return kept.getList("npcs", Tag.TAG_COMPOUND).size();
        List<CnpcStanding> npcs = merged(kept, CnpcStanding.read(world));
        ListTag list = new ListTag();
        for (CnpcStanding npc : npcs) {
            CompoundTag entry = new CompoundTag();
            entry.putString("dimension", npc.dimension());
            entry.put("entity", npc.entity());
            list.add(entry);
        }
        CompoundTag saved = new CompoundTag();
        saved.put("npcs", list);
        write(saved);
        return npcs.size();
    }

    /** Those in the world files, and those that were rescued from them earlier. */
    public List<CnpcStanding> all(boolean modInstalled) throws IOException {
        CompoundTag kept = Files.exists(file) ? NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()) : null;
        return merged(kept, modInstalled || kept == null ? CnpcStanding.read(world) : List.of());
    }

    private static List<CnpcStanding> merged(CompoundTag kept, List<CnpcStanding> inWorld) {
        Map<UUID, CnpcStanding> all = new LinkedHashMap<>();
        if (kept != null) {
            for (CompoundTag entry : CnpcNbt.compounds(kept.getList("npcs", Tag.TAG_COMPOUND))) {
                CnpcStanding npc = new CnpcStanding(entry.getString("dimension"), entry.getCompound("entity"));
                all.put(npc.uuid(), npc);
            }
        }
        inWorld.forEach(npc -> all.put(npc.uuid(), npc));
        return List.copyOf(all.values());
    }

    private void write(CompoundTag saved) throws IOException {
        Files.createDirectories(file.getParent());
        Path part = file.resolveSibling(file.getFileName() + ".part");
        NbtIo.writeCompressed(saved, part);
        Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
