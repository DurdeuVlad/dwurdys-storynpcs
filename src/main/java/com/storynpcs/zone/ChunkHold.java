package com.storynpcs.zone;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;

/** Keeps a part of the world loaded while something is built or taken away there, whoever walks off. */
public final class ChunkHold implements AutoCloseable {

    private static final TicketType<ChunkPos> TICKET =
            TicketType.create("storynpcs_zone", Comparator.comparingLong(ChunkPos::toLong));
    /** Near enough that the animals and NPCs in the chunk are there as well. */
    private static final int RADIUS = 2;
    /** Land that nobody has seen yet has to be made first. All of a village at once would stop the server for seconds. */
    private static final int LOADING_AT_ONCE = 8;

    private final ServerLevel level;
    private final Set<ChunkPos> chunks = new HashSet<>();
    private final ArrayDeque<ChunkPos> waiting = new ArrayDeque<>();
    private final Set<ChunkPos> loading = new HashSet<>();

    public ChunkHold(ServerLevel level) { this.level = level; }

    public void add(ChunkPos chunk) {
        if (chunks.add(chunk)) waiting.add(chunk);
    }

    /** The zone and this many blocks around it. */
    void add(ZoneFrame frame, int around) {
        int fromX = frame.corner().getX() - around >> 4, toX = frame.end().getX() + around >> 4;
        int fromZ = frame.corner().getZ() - around >> 4, toZ = frame.end().getZ() + around >> 4;
        for (int x = fromX; x <= toX; x++) {
            for (int z = fromZ; z <= toZ; z++) add(new ChunkPos(x, z));
        }
    }

    /** Asks for the next chunks when the ones before are there, so call it in every tick until it is true. */
    public boolean isLoaded() {
        loading.removeIf(this::isThere);
        while (loading.size() < LOADING_AT_ONCE && !waiting.isEmpty()) {
            ChunkPos chunk = waiting.remove();
            level.getChunkSource().addRegionTicket(TICKET, chunk, RADIUS, chunk);
            if (!isThere(chunk)) loading.add(chunk);
        }
        return loading.isEmpty() && waiting.isEmpty();
    }

    private boolean isThere(ChunkPos chunk) {
        return level.getChunkSource().getChunkNow(chunk.x, chunk.z) != null && level.areEntitiesLoaded(chunk.toLong());
    }

    @Override
    public void close() {
        chunks.forEach(chunk -> level.getChunkSource().removeRegionTicket(TICKET, chunk, RADIUS, chunk));
        chunks.clear();
        waiting.clear();
        loading.clear();
    }
}
