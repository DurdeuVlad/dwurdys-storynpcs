package com.storynpcs.runtime.site;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.schematic.Schematic;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The blocks of one look, ready to be asked. Where it says nothing, the block of the world is seen: what is
 * the same in the look and in the world is not in the file, so changes of the world show in every look.
 */
public final class LookBlocks {

    /** What stands in a file where the world shows. */
    static final String WORLD = "minecraft:structure_void";

    private final NamespacedId site;
    private final String key;
    private final RegionArea area;
    private final int width;
    private final int length;
    /** One above the place in {@link #palette}; 0 is a block of the world. */
    private final char[] cells;
    private final List<BlockState> palette;
    private final Long2ObjectOpenHashMap<CompoundTag> contents = new Long2ObjectOpenHashMap<>();

    /** @param states what the palette of the schematic means here; null for blocks of the world */
    LookBlocks(NamespacedId site, String key, RegionArea area, Schematic blocks, BlockState[] states) {
        this.site = site;
        this.key = key;
        this.area = area;
        this.width = blocks.width();
        this.length = blocks.length();
        if (!fits(area, blocks)) throw new IllegalArgumentException("the look has another size than its site");
        this.palette = new ArrayList<>(states.length);
        char[] places = new char[states.length];
        for (int i = 0; i < states.length; i++) {
            if (states[i] == null) continue;
            palette.add(states[i]);
            places[i] = (char) palette.size();
        }
        int[] all = blocks.blocks();
        this.cells = new char[all.length];
        for (int i = 0; i < all.length; i++) cells[i] = places[all[i]];
        for (var one : blocks.blockEntities()) {
            BlockPos pos = new BlockPos(area.x1() + one.x(), area.y1() + one.y(), area.z1() + one.z());
            if (at(pos.getX(), pos.getY(), pos.getZ()) != null) contents.put(pos.asLong(), one.data());
        }
    }

    static boolean fits(RegionArea area, Schematic blocks) {
        return blocks.width() == area.x2() - area.x1() + 1 && blocks.height() == area.y2() - area.y1() + 1
                && blocks.length() == area.z2() - area.z1() + 1;
    }

    /** The same blocks at the same places in the world, for an area with other corners. */
    static Schematic cut(Schematic blocks, RegionArea before, RegionArea after) {
        int width = after.x2() - after.x1() + 1, height = after.y2() - after.y1() + 1, length = after.z2() - after.z1() + 1;
        List<String> palette = new ArrayList<>(blocks.palette());
        // A name that is in the list twice would be lost in the file.
        if (!palette.contains(WORLD)) palette.add(WORLD);
        int world = palette.indexOf(WORLD);
        int[] old = blocks.blocks(), cells = new int[width * height * length];
        int at = 0;
        for (int y = after.y1(); y <= after.y2(); y++) {
            for (int z = after.z1(); z <= after.z2(); z++) {
                for (int x = after.x1(); x <= after.x2(); x++, at++) {
                    cells[at] = !before.contains(x, y, z) ? world
                            : old[((y - before.y1()) * blocks.length() + z - before.z1()) * blocks.width() + x - before.x1()];
                }
            }
        }
        List<Schematic.BlockEntityRecord> contents = new ArrayList<>();
        for (var one : blocks.blockEntities()) {
            int x = one.x() + before.x1(), y = one.y() + before.y1(), z = one.z() + before.z1();
            if (after.contains(x, y, z)) {
                contents.add(new Schematic.BlockEntityRecord(x - after.x1(), y - after.y1(), z - after.z1(), one.id(), one.data()));
            }
        }
        return new Schematic(blocks.name(), width, height, length, palette, cells, contents, List.of());
    }

    public NamespacedId site() { return site; }

    public String key() { return key; }

    public RegionArea area() { return area; }

    private int index(int x, int y, int z) {
        return ((y - area.y1()) * length + z - area.z1()) * width + x - area.x1();
    }

    /** Null where the block of the world is seen, and everywhere outside. */
    public @Nullable BlockState at(int x, int y, int z) {
        if (!area.contains(x, y, z)) return null;
        char cell = cells[index(x, y, z)];
        return cell == 0 ? null : palette.get(cell - 1);
    }

    /** What is written on a sign, for example; null for nothing. */
    public @Nullable CompoundTag contents(BlockPos pos) { return contents.get(pos.asLong()); }

    /** For doors, which players open and close. Until the look is loaded again. */
    void set(BlockPos pos, BlockState state) {
        int place = palette.indexOf(state);
        if (place < 0) {
            if (palette.size() >= Character.MAX_VALUE) return;
            palette.add(state);
            place = palette.size() - 1;
        }
        cells[index(pos.getX(), pos.getY(), pos.getZ())] = (char) (place + 1);
    }
}
