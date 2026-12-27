package com.storynpcs.dungeon;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.dungeon.Dungeon;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.zone.ChunkHold;
import com.storynpcs.zone.WorldCopy;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Puts a building on a piece of land, a part in each tick, whatever stood there before. */
final class Copying implements AutoCloseable {

    private static final int LOOKS_BETWEEN_CLOCKS = 256;
    /** Things that were thrown or shot a little beyond the walls. */
    private static final int AROUND = 32;

    private final ServerLevel level;
    private final Copy copy;
    private final Schematic blocks;
    private final int[] cells;
    private final BlockState[] palette;
    private final Map<BlockPos, CompoundTag> contents = new HashMap<>();
    private final ChunkHold hold;
    /** Where the building goes. */
    private final RegionArea place;
    /** That, and what stood here before. */
    private final RegionArea all;
    private final List<ChunkPos> chunks;
    private int chunk;
    private int step;
    private boolean isCleared;

    Copying(ServerLevel level, Copy copy, Dungeon dungeon, Building building) {
        this.level = level;
        this.copy = copy;
        this.blocks = building.blocks();
        this.cells = blocks.blocks();
        Set<String> unknown = new LinkedHashSet<>();
        this.palette = WorldCopy.palette(level, blocks.palette(), Rotation.NONE, unknown);
        if (!unknown.isEmpty()) {
            StoryNpcs.LOGGER.warn("The dungeon {} has blocks that do not exist here: {}", dungeon.getId(),
                    String.join(", ", unknown));
        }
        BlockPos corner = copy.block(dungeon.getCorner().x(), dungeon.getCorner().y(), dungeon.getCorner().z());
        this.place = new RegionArea(corner.getX(), corner.getY(), corner.getZ(), corner.getX() + blocks.width() - 1,
                corner.getY() + blocks.height() - 1, corner.getZ() + blocks.length() - 1);
        blocks.blockEntities().forEach(one -> contents.put(corner.offset(one.x(), one.y(), one.z()), one.data()));
        // Known as built before the first block is there, in case the server stops halfway.
        copy.grow(new RegionArea(place.x1() - copy.corner().getX(), place.y1(), place.z1() - copy.corner().getZ(),
                place.x2() - copy.corner().getX(), place.y2(), place.z2() - copy.corner().getZ()));
        this.all = copy.inWorld(copy.built);
        this.hold = new ChunkHold(level);
        this.chunks = ChunkPos.rangeClosed(new ChunkPos(all.x1() >> 4, all.z1() >> 4),
                new ChunkPos(all.x2() >> 4, all.z2() >> 4)).toList();
        chunks.forEach(hold::add);
    }

    /** @return whether everything is in its place */
    boolean go(long nanos) {
        if (!hold.isLoaded()) return false;
        if (!isCleared) {
            clear(level, all);
            isCleared = true;
        }
        long end = System.nanoTime() + nanos;
        while (chunk < chunks.size()) {
            if (goOn(chunks.get(chunk), end)) {
                chunk++;
                step = 0;
            } else {
                return false;
            }
        }
        // Only the building is left of what stood here.
        copy.built = new RegionArea(place.x1() - copy.corner().getX(), place.y1(), place.z1() - copy.corner().getZ(),
                place.x2() - copy.corner().getX(), place.y2(), place.z2() - copy.corner().getZ());
        return true;
    }

    /** @return whether the chunk is done; otherwise the time is over */
    private boolean goOn(ChunkPos where, long end) {
        int fromX = Math.max(all.x1(), where.getMinBlockX()), toX = Math.min(all.x2(), where.getMaxBlockX());
        int fromZ = Math.max(all.z1(), where.getMinBlockZ()), toZ = Math.min(all.z2(), where.getMaxBlockZ());
        int width = toX - fromX + 1, length = toZ - fromZ + 1;
        int steps = width * length * (all.y2() - all.y1() + 1);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        var there = level.getChunk(where.x, where.z);
        for (; step < steps; step++) {
            if (step % LOOKS_BETWEEN_CLOCKS == 0 && System.nanoTime() > end) return false;
            pos.set(fromX + step % width, all.y1() + step / (width * length), fromZ + step / width % length);
            BlockState wanted = wanted(pos);
            BlockState now = there.getBlockState(pos);
            // What a block holds is never the same after somebody played here.
            if (now != wanted || wanted.hasBlockEntity()) {
                WorldCopy.put(level, pos.immutable(), wanted, wanted.hasBlockEntity() ? contents.get(pos) : null);
            }
        }
        return true;
    }

    private BlockState wanted(BlockPos pos) {
        if (!place.contains(pos.getX(), pos.getY(), pos.getZ())) return Blocks.AIR.defaultBlockState();
        int at = ((pos.getY() - place.y1()) * blocks.length() + pos.getZ() - place.z1()) * blocks.width()
                + pos.getX() - place.x1();
        BlockState state = cells[at] < 0 || cells[at] >= palette.length ? null : palette[cells[at]];
        return state == null ? Blocks.AIR.defaultBlockState() : state;
    }

    int percent() { return chunks.isEmpty() ? 100 : Mth.clamp(100 * chunk / chunks.size(), 0, 99); }

    /** Everybody goes but players. */
    static void clear(ServerLevel level, @Nullable RegionArea world) {
        if (world == null) return;
        AABB box = new AABB(world.x1(), level.getMinBuildHeight(), world.z1(), world.x2() + 1, level.getMaxBuildHeight(),
                world.z2() + 1).inflate(AROUND);
        level.getEntities((Entity) null, box, one -> !(one instanceof Player)).forEach(Entity::discard);
    }

    /** Keeps the land loaded for as long as it is used. */
    ChunkHold hold() { return hold; }

    @Override
    public void close() { hold.close(); }
}
