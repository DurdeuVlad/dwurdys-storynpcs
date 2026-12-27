package com.storynpcs.runtime.site;

import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.zone.ChunkHold;
import com.storynpcs.zone.WorldCopy;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Fills a building place with the world as it is seen in a look, or empties it, a part in each tick. */
final class SiteJob implements AutoCloseable {

    private static final int LOOKS_BETWEEN_CLOCKS = 256;
    /** Things that were thrown a little beyond the edge. */
    private static final int AROUND = 32;

    private final ServerLevel place;
    private final RegionArea box;
    private final @Nullable ServerLevel world;
    private final @Nullable LookBlocks look;
    private final ChunkHold hold;
    private final @Nullable ChunkHold source;
    private final List<ChunkPos> chunks;
    private int chunk;
    private int step;
    private boolean isCleared;

    /**
     * @param world whose blocks stand there afterwards; null to leave nothing
     * @param look  what is seen in that world; null for the world as it is
     */
    SiteJob(ServerLevel place, RegionArea box, @Nullable ServerLevel world, @Nullable LookBlocks look) {
        this.place = place;
        this.box = box;
        this.world = world;
        this.look = look;
        this.chunks = chunks(box);
        this.hold = hold(place, box);
        this.source = world == null ? null : hold(world, box);
    }

    static List<ChunkPos> chunks(RegionArea box) {
        return ChunkPos.rangeClosed(new ChunkPos(box.x1() >> 4, box.z1() >> 4), new ChunkPos(box.x2() >> 4, box.z2() >> 4)).toList();
    }

    static ChunkHold hold(ServerLevel level, RegionArea box) {
        ChunkHold hold = new ChunkHold(level);
        chunks(box).forEach(hold::add);
        return hold;
    }

    /** @return whether everything is in its place */
    boolean go(long nanos) {
        boolean ready = hold.isLoaded();
        if (source != null) ready &= source.isLoaded();
        if (!ready) return false;
        if (!isCleared) {
            AABB land = new AABB(box.x1(), place.getMinBuildHeight(), box.z1(), box.x2() + 1, place.getMaxBuildHeight(), box.z2() + 1);
            place.getEntities((Entity) null, land.inflate(AROUND), one -> !(one instanceof Player)).forEach(Entity::discard);
            isCleared = true;
        }
        long end = System.nanoTime() + nanos;
        while (chunk < chunks.size()) {
            if (!goOn(chunks.get(chunk), end)) return false;
            chunk++;
            step = 0;
        }
        return true;
    }

    /** @return whether the chunk is done; otherwise the time is over */
    private boolean goOn(ChunkPos where, long end) {
        int fromX = Math.max(box.x1(), where.getMinBlockX()), toX = Math.min(box.x2(), where.getMaxBlockX());
        int fromZ = Math.max(box.z1(), where.getMinBlockZ()), toZ = Math.min(box.z2(), where.getMaxBlockZ());
        int width = toX - fromX + 1, length = toZ - fromZ + 1;
        int steps = width * length * (box.y2() - box.y1() + 1);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (; step < steps; step++) {
            if (step % LOOKS_BETWEEN_CLOCKS == 0 && System.nanoTime() > end) return false;
            pos.set(fromX + step % width, box.y1() + step / (width * length), fromZ + step / width % length);
            BlockState wanted = Blocks.AIR.defaultBlockState();
            CompoundTag contents = null;
            if (world != null) {
                BlockState seen = look == null ? null : look.at(pos.getX(), pos.getY(), pos.getZ());
                wanted = seen == null ? world.getBlockState(pos) : seen;
                if (wanted.hasBlockEntity()) contents = seen == null ? contents(world, pos) : look.contents(pos);
            }
            if (place.getBlockState(pos) != wanted || wanted.hasBlockEntity()) WorldCopy.put(place, pos.immutable(), wanted, contents);
        }
        return true;
    }

    /** What is written on a sign, for example. Never what lies in a chest: that would double it. */
    static @Nullable CompoundTag contents(ServerLevel level, BlockPos pos) {
        BlockEntity entity = level.getBlockEntity(pos);
        return entity == null || entity instanceof Container ? null : entity.saveWithoutMetadata(level.registryAccess());
    }

    @Override
    public void close() {
        hold.close();
        if (source != null) source.close();
    }
}
