package com.storynpcs.zone;

import com.storynpcs.migration.MinecraftUpgrade;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Blocks to put into a world, each place once. Neighbours are not told, so nothing falls, flows or
 * pops off while only half of it is there.
 */
final class BlockChanges {

    private final Map<Long, BlockState> states = new LinkedHashMap<>();
    private final Map<Long, CompoundTag> contents = new HashMap<>();

    void put(BlockPos pos, BlockState state) { states.put(pos.asLong(), state); }

    /** @param data what the block holds, such as the items in a chest */
    void putContents(BlockPos pos, CompoundTag data) { contents.put(pos.asLong(), data); }

    BlockState get(BlockPos pos) { return states.get(pos.asLong()); }

    void remove(BlockPos pos) { states.remove(pos.asLong()); }

    int size() { return states.size(); }

    Iterable<Long> places() { return states.keySet(); }

    /** What is there now in all these places, to put it back one day. */
    BlockChanges before(ServerLevel level) {
        BlockChanges before = new BlockChanges();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (long place : states.keySet()) {
            pos.set(place);
            BlockState state = level.getBlockState(pos);
            before.states.put(place, state);
            BlockEntity entity = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
            if (entity != null) before.contents.put(place, entity.saveWithFullMetadata(level.registryAccess()));
        }
        return before;
    }

    /** Puts the blocks into the world, a part at a time. */
    final class Work {
        private final ServerLevel level;
        private final Iterator<Map.Entry<Long, BlockState>> left = states.entrySet().iterator();
        private int done;

        Work(ServerLevel level) { this.level = level; }

        /** @return whether everything is in its place */
        boolean go(int blocks) {
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int i = 0; i < blocks && left.hasNext(); i++, done++) {
                var next = left.next();
                BlockPos at = pos.set(next.getKey()).immutable();
                WorldCopy.put(level, at, next.getValue(), contents.get(next.getKey()));
            }
            return !left.hasNext();
        }

        int percent() { return states.isEmpty() ? 100 : (int) (100L * done / states.size()); }
    }

    // ---- as a file ----

    byte[] toBytes() throws IOException {
        Map<BlockState, Integer> indexOf = new HashMap<>();
        ListTag palette = new ListTag();
        long[] places = new long[states.size()];
        int[] blocks = new int[states.size()];
        int at = 0;
        for (var one : states.entrySet()) {
            places[at] = one.getKey();
            blocks[at++] = indexOf.computeIfAbsent(one.getValue(), state -> {
                palette.add(NbtUtils.writeBlockState(state));
                return palette.size() - 1;
            });
        }
        ListTag entities = new ListTag();
        contents.forEach((place, data) -> {
            CompoundTag entry = new CompoundTag();
            entry.putLong("Pos", place);
            entry.put("Data", data);
            entities.add(entry);
        });
        CompoundTag root = new CompoundTag();
        root.putInt(MinecraftUpgrade.DATA_VERSION, MinecraftUpgrade.currentVersion());
        root.put("Palette", palette);
        root.putLongArray("Places", places);
        root.putIntArray("Blocks", blocks);
        root.put("Contents", entities);
        var out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(root, out);
        return out.toByteArray();
    }

    static BlockChanges fromBytes(byte[] bytes, HolderLookup.Provider registries) throws IOException {
        CompoundTag root = current(NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.unlimitedHeap()));
        HolderGetter<Block> known = registries.lookupOrThrow(Registries.BLOCK);
        BlockState[] palette = root.getList("Palette", Tag.TAG_COMPOUND).stream()
                .map(one -> NbtUtils.readBlockState(known, (CompoundTag) one)).toArray(BlockState[]::new);
        long[] places = root.getLongArray("Places");
        int[] blocks = root.getIntArray("Blocks");
        if (places.length != blocks.length) throw new IOException("the file is damaged");
        BlockChanges changes = new BlockChanges();
        for (int i = 0; i < places.length; i++) {
            if (blocks[i] < 0 || blocks[i] >= palette.length) throw new IOException("the file is damaged");
            changes.states.put(places[i], palette[blocks[i]]);
        }
        for (Tag one : root.getList("Contents", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) one;
            changes.contents.put(entry.getLong("Pos"), entry.getCompound("Data"));
        }
        return changes;
    }

    /**
     * The file in the format of this Minecraft. Before StoryNPCs 1.9.0 it did not say which Minecraft wrote it.
     * A block that got a new name since 1.20.1 is found all the same, and what a block holds shows its age by its items.
     */
    static CompoundTag current(CompoundTag root) {
        int version = root.getInt(MinecraftUpgrade.DATA_VERSION);
        ListTag palette = root.getList("Palette", Tag.TAG_COMPOUND);
        for (int i = 0; i < palette.size(); i++) {
            palette.set(i, MinecraftUpgrade.blockState(palette.getCompound(i),
                    version > 0 ? version : MinecraftUpgrade.MINECRAFT_1_20_1));
        }
        for (Tag one : root.getList("Contents", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) one, data = entry.getCompound("Data");
            entry.put("Data", MinecraftUpgrade.blockEntity(data.getString("id"), data, version > 0 ? version
                    : MinecraftUpgrade.holdsOldItems(data) ? MinecraftUpgrade.MINECRAFT_1_20_1 : 0));
        }
        return root;
    }
}
