package com.storynpcs.migration.cnpc;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Keeps the NPCs and blocks of a world whose CustomNPCs was removed. Minecraft deletes them
 * for good when their part of the world loads for the first time without the mod,
 * which is before anybody can type a command. So they are copied into a file
 * while the server starts.
 */
public final class CnpcRescue {

    private static final Logger LOGGER = LoggerFactory.getLogger(CnpcRescue.class);

    /** Written while CustomNPCs is back: the next start without it has to look again. */
    private static final String LOOK_AGAIN = "lookAgain";

    private static final String NPCS = "npcs";
    private static final String BLOCKS = "blocks";

    /** What a world still has of CustomNPCs. */
    public record Found(List<CnpcStanding> npcs, List<CnpcBlock> blocks) {}

    /** How much of it is kept. */
    public record Kept(int npcs, int blocks) {
        public boolean isEmpty() { return npcs + blocks == 0; }
    }

    private final Path world;
    private final Path file;

    public CnpcRescue(Path world) {
        this.world = world;
        this.file = world.resolve("storynpcs").resolve("import-cache").resolve("customnpcs-npcs.dat");
    }

    /**
     * To be called before the world loads.
     *
     * @return what is kept of a removed CustomNPCs
     */
    public Kept beforeWorldLoads(boolean modInstalled) throws IOException {
        if (!Files.isDirectory(world.resolve("customnpcs"))) return new Kept(0, 0);
        CompoundTag kept = Files.exists(file) ? NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()) : null;
        if (modInstalled) {
            if (kept != null && !kept.getBoolean(LOOK_AGAIN)) {
                kept.putBoolean(LOOK_AGAIN, true);
                write(kept);
            }
            return new Kept(0, 0);
        }
        if (kept != null && !kept.getBoolean(LOOK_AGAIN)) {
            return new Kept(kept.getList(NPCS, Tag.TAG_COMPOUND).size(), kept.getList(BLOCKS, Tag.TAG_COMPOUND).size());
        }
        LOGGER.info("CustomNPCs was removed from this world. Looking for its NPCs and blocks, to keep them. "
                + "This happens only once and can take a few minutes in a very large world.");
        List<CnpcStanding> npcs = merged(npcs(kept), CnpcStanding.read(world), CnpcStanding::uuid);
        List<CnpcBlock> blocks = merged(blocks(kept), CnpcBlock.read(world), CnpcBlock::place);
        ListTag list = new ListTag();
        for (CnpcStanding npc : npcs) {
            CompoundTag entry = new CompoundTag();
            entry.putString("dimension", npc.dimension());
            entry.put("entity", npc.entity());
            list.add(entry);
        }
        CompoundTag saved = new CompoundTag();
        saved.put(NPCS, list);
        ListTag placed = new ListTag();
        blocks.forEach(block -> placed.add(block.save()));
        saved.put(BLOCKS, placed);
        write(saved);
        return new Kept(npcs.size(), blocks.size());
    }

    /**
     * What is in the world files, and what was rescued from them earlier. While
     * CustomNPCs is installed its blocks are left out: their turn comes when it
     * is removed, and reading a large world would hold up the running server.
     */
    public Found all(boolean modInstalled) throws IOException {
        CompoundTag kept = Files.exists(file) ? NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()) : null;
        boolean read = modInstalled || kept == null;
        return new Found(merged(npcs(kept), read ? CnpcStanding.read(world) : List.of(), CnpcStanding::uuid),
                modInstalled ? List.of() : blocks(kept));
    }

    private static List<CnpcStanding> npcs(CompoundTag kept) {
        return kept == null ? List.of() : CnpcNbt.compounds(kept.getList(NPCS, Tag.TAG_COMPOUND)).stream()
                .map(entry -> new CnpcStanding(entry.getString("dimension"), entry.getCompound("entity"))).toList();
    }

    private static List<CnpcBlock> blocks(CompoundTag kept) {
        return kept == null ? List.of() : CnpcNbt.compounds(kept.getList(BLOCKS, Tag.TAG_COMPOUND)).stream()
                .map(CnpcBlock::load).toList();
    }

    /** What is in the world now wins over what was kept of the same thing. */
    private static <T, K> List<T> merged(List<T> kept, List<T> inWorld, Function<T, K> same) {
        Map<K, T> all = new LinkedHashMap<>();
        kept.forEach(one -> all.put(same.apply(one), one));
        inWorld.forEach(one -> all.put(same.apply(one), one));
        return List.copyOf(all.values());
    }

    private void write(CompoundTag saved) throws IOException {
        Files.createDirectories(file.getParent());
        Path part = file.resolveSibling(file.getFileName() + ".part");
        NbtIo.writeCompressed(saved, part);
        Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
