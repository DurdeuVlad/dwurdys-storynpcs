package com.storynpcs.runtime;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.storynpcs.StoryNpcs;
import com.storynpcs.block.ScriptBlockEntity;
import com.storynpcs.block.StoryBlockEntity;
import com.storynpcs.migration.cnpc.CnpcImport;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Blocks of an imported world on the way to their places. As {@link ImportedNpcs},
 * each one waits until somebody loads its part of the world. It also waits for as
 * long as CustomNPCs is installed, because the old block still stands there.
 */
public final class ImportedBlocks extends SavedData {

    /**
     * @param block    as in a command, such as {@code storynpcs:mailbox[facing=east]}
     * @param settings as {@code BlockKind} writes them, or blank for a block without
     * @param memory   what its scripts have saved
     */
    public record Waiting(BlockPos pos, String block, String settings, CompoundTag memory) {}

    private static final String FILE = "storynpcs_imported_blocks";
    private static final int CHECK_EVERY_TICKS = 10;
    private static final int AT_ONCE = 200;

    /** Dimension to chunk to blocks. */
    private final Map<String, Map<Long, List<Waiting>>> waiting = new LinkedHashMap<>();
    /** Dimension to places whose block was brought over, even if somebody removed it since. */
    private final Map<String, Set<Long>> seen = new LinkedHashMap<>();

    public static ImportedBlocks of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(ImportedBlocks::new, ImportedBlocks::load), FILE);
    }

    /** Whether no import has brought blocks over yet. */
    public boolean isEmpty() { return seen.isEmpty(); }

    public boolean knows(String dimension, BlockPos pos) {
        return seen.getOrDefault(dimension, Set.of()).contains(pos.asLong());
    }

    /** @return false when it was brought over before */
    public boolean add(String dimension, Waiting block) {
        if (!seen.computeIfAbsent(dimension, d -> new HashSet<>()).add(block.pos().asLong())) return false;
        enqueue(dimension, block);
        setDirty();
        return true;
    }

    private void enqueue(String dimension, Waiting block) {
        waiting.computeIfAbsent(dimension, d -> new LinkedHashMap<>())
                .computeIfAbsent(new ChunkPos(block.pos()).toLong(), c -> new ArrayList<>()).add(block);
    }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % CHECK_EVERY_TICKS != 0 || CnpcImport.modInstalled()) return;
        ImportedBlocks blocks = of(server);
        if (blocks.waiting.isEmpty()) return;
        int left = AT_ONCE;
        for (ServerLevel level : server.getAllLevels()) {
            Map<Long, List<Waiting>> chunks = blocks.waiting.get(level.dimension().location().toString());
            if (chunks == null) continue;
            for (Iterator<Map.Entry<Long, List<Waiting>>> all = chunks.entrySet().iterator(); all.hasNext() && left > 0;) {
                var chunk = all.next();
                if (!level.hasChunk(ChunkPos.getX(chunk.getKey()), ChunkPos.getZ(chunk.getKey()))) continue;
                List<Waiting> here = chunk.getValue();
                List<Waiting> now = here.subList(0, Math.min(left, here.size()));
                left -= now.size();
                now.forEach(block -> place(level, block));
                now.clear();
                blocks.setDirty();
                if (here.isEmpty()) all.remove();
            }
        }
        blocks.waiting.values().removeIf(Map::isEmpty);
    }

    private static void place(ServerLevel level, Waiting block) {
        BlockPos pos = block.pos();
        // Without the mod its blocks are air. Anything else was built there since.
        if (!level.getBlockState(pos).canBeReplaced()) return;
        BlockState state;
        try {
            state = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), block.block(), false).blockState();
        } catch (CommandSyntaxException impossible) {
            StoryNpcs.LOGGER.warn("The imported block {} cannot be placed: {}", block.block(), impossible.getMessage());
            return;
        }
        // Neighbors are not told, so that nothing around it falls or breaks while the rest is still missing.
        int quietly = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        if (state.hasProperty(DoorBlock.HALF)) {
            if (!level.getBlockState(pos.above()).canBeReplaced()) return;
            level.setBlock(pos.above(), state.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), quietly);
        }
        level.setBlock(pos, state, quietly);
        if (!(level.getBlockEntity(pos) instanceof StoryBlockEntity<?> placed) || block.settings().isEmpty()) return;
        placed.apply(placed.kind().read(block.settings()));
        if (placed instanceof ScriptBlockEntity<?> scripted) scripted.data().merge(block.memory());
    }

    // ---- saving ----

    private static ImportedBlocks load(CompoundTag saved, HolderLookup.Provider registries) {
        ImportedBlocks blocks = new ImportedBlocks();
        CompoundTag seen = saved.getCompound("seen");
        for (String dimension : seen.getAllKeys()) {
            Set<Long> places = new HashSet<>();
            for (long place : seen.getLongArray(dimension)) places.add(place);
            blocks.seen.put(dimension, places);
        }
        for (Tag entry : saved.getList("waiting", Tag.TAG_COMPOUND)) {
            CompoundTag block = (CompoundTag) entry;
            blocks.enqueue(block.getString("dimension"), new Waiting(BlockPos.of(block.getLong("pos")),
                    block.getString("block"), block.getString("settings"), block.getCompound("memory")));
        }
        return blocks;
    }

    @Override
    public CompoundTag save(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag places = new CompoundTag();
        seen.forEach((dimension, all) -> places.putLongArray(dimension,
                all.stream().mapToLong(Long::longValue).sorted().toArray()));
        saved.put("seen", places);
        ListTag all = new ListTag();
        waiting.forEach((dimension, chunks) -> chunks.values().forEach(blocks -> blocks.forEach(block -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("dimension", dimension);
            entry.put("pos", LongTag.valueOf(block.pos().asLong()));
            entry.putString("block", block.block());
            entry.putString("settings", block.settings());
            if (!block.memory().isEmpty()) entry.put("memory", block.memory());
            all.add(entry);
        })));
        saved.put("waiting", all);
        return saved;
    }
}
