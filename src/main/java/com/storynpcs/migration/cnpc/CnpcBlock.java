package com.storynpcs.migration.cnpc;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * A block of CustomNPCs that somebody placed in the world.
 *
 * @param block its name without "customnpcs:"
 * @param state its properties, such as rotation
 * @param data  what was saved about it
 */
public record CnpcBlock(String dimension, String block, CompoundTag state, CompoundTag data) {

    private static final String MOD = "customnpcs:";
    private static final int WIDTH = 16;
    private static final int LEAST_BITS = 4;

    public BlockPos pos() { return new BlockPos(x(), y(), z()); }
    public int x() { return data.getIntOr("x", 0); }
    public int y() { return data.getIntOr("y", 0); }
    public int z() { return data.getIntOr("z", 0); }

    /** "world/overworld 12 64 -30": what stands for the file name in the report. */
    public String place() {
        return "world/" + dimension.replaceFirst("^minecraft:", "") + " " + x() + " " + y() + " " + z();
    }

    /** All that it is, for the translator and to be kept in a file. */
    public CompoundTag save() {
        CompoundTag saved = new CompoundTag();
        saved.putString("dimension", dimension);
        saved.putString("block", block);
        saved.put("state", state);
        saved.put("data", data);
        return saved;
    }

    static CnpcBlock load(CompoundTag saved) {
        return new CnpcBlock(saved.getStringOr("dimension", ""), saved.getStringOr("block", ""), saved.getCompoundOrEmpty("state"),
                saved.getCompoundOrEmpty("data"));
    }

    /** All of them in a world folder. Each block of CustomNPCs has saved data of its own, which leads to it. */
    public static List<CnpcBlock> read(Path world) throws IOException {
        return CnpcWorldFiles.read(world, "region", (dimension, chunk, found) -> {
            for (CompoundTag data : CnpcNbt.compounds(chunk, "block_entities")) {
                if (!data.getStringOr("id", "").startsWith(MOD)) continue;
                CompoundTag state = stateAt(chunk, data.getIntOr("x", 0), data.getIntOr("y", 0), data.getIntOr("z", 0));
                CompoundTag properties = state.getCompoundOrEmpty("Properties");
                // The upper half of a door comes with the lower one.
                if (!state.getStringOr("Name", "").startsWith(MOD) || properties.getStringOr("half", "").equals("upper")) continue;
                found.add(new CnpcBlock(dimension, state.getStringOr("Name", "").substring(MOD.length()),
                        properties.copy(), data.copy()));
            }
        });
    }

    /** The block at a place: its number in the list of the section's blocks is packed into longs. */
    private static CompoundTag stateAt(CompoundTag chunk, int x, int y, int z) {
        for (CompoundTag section : CnpcNbt.compounds(chunk, "sections")) {
            if (section.getByteOr("Y", (byte) 0) != y >> 4) continue;
            CompoundTag blocks = section.getCompoundOrEmpty("block_states");
            ListTag palette = blocks.getListOrEmpty("palette");
            if (palette.size() < 2) return palette.getCompoundOrEmpty(0);
            int bits = Math.max(LEAST_BITS, Integer.SIZE - Integer.numberOfLeadingZeros(palette.size() - 1));
            int index = ((y & 15) * WIDTH + (z & 15)) * WIDTH + (x & 15);
            int inLong = Long.SIZE / bits;
            long[] packed = blocks.getLongArray("data").orElse(new long[0]);
            if (index / inLong >= packed.length) break;
            return palette.getCompoundOrEmpty((int) (packed[index / inLong] >>> index % inLong * bits & (1L << bits) - 1));
        }
        return new CompoundTag();
    }
}
