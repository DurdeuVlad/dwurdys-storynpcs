package com.storynpcs.migration.cnpc;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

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
    public int x() { return data.getInt("x"); }
    public int y() { return data.getInt("y"); }
    public int z() { return data.getInt("z"); }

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
        return new CnpcBlock(saved.getString("dimension"), saved.getString("block"), saved.getCompound("state"),
                saved.getCompound("data"));
    }

    /** All of them in a world folder. Each block of CustomNPCs has saved data of its own, which leads to it. */
    public static List<CnpcBlock> read(Path world) throws IOException {
        return CnpcWorldFiles.read(world, "region", (dimension, chunk, found) -> {
            for (CompoundTag data : CnpcNbt.compounds(chunk, "block_entities")) {
                if (!data.getString("id").startsWith(MOD)) continue;
                CompoundTag state = stateAt(chunk, data.getInt("x"), data.getInt("y"), data.getInt("z"));
                CompoundTag properties = state.getCompound("Properties");
                // The upper half of a door comes with the lower one.
                if (!state.getString("Name").startsWith(MOD) || properties.getString("half").equals("upper")) continue;
                found.add(new CnpcBlock(dimension, state.getString("Name").substring(MOD.length()),
                        properties.copy(), data.copy()));
            }
        });
    }

    /** The block at a place: its number in the list of the section's blocks is packed into longs. */
    private static CompoundTag stateAt(CompoundTag chunk, int x, int y, int z) {
        for (CompoundTag section : CnpcNbt.compounds(chunk, "sections")) {
            if (section.getByte("Y") != y >> 4) continue;
            CompoundTag blocks = section.getCompound("block_states");
            ListTag palette = blocks.getList("palette", Tag.TAG_COMPOUND);
            if (palette.size() < 2) return palette.getCompound(0);
            int bits = Math.max(LEAST_BITS, Integer.SIZE - Integer.numberOfLeadingZeros(palette.size() - 1));
            int index = ((y & 15) * WIDTH + (z & 15)) * WIDTH + (x & 15);
            int inLong = Long.SIZE / bits;
            long[] packed = blocks.getLongArray("data");
            if (index / inLong >= packed.length) break;
            return palette.getCompound((int) (packed[index / inLong] >>> index % inLong * bits & (1L << bits) - 1));
        }
        return new CompoundTag();
    }
}
