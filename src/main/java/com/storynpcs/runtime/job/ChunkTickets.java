package com.storynpcs.runtime.job;

import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.common.world.ForgeChunkManager;

/**
 * The chunks that an NPC with the CHUNK_LOADER job keeps loaded. Each NPC has a claim of its own, saved with
 * the world, so letting go never touches what {@code /forceload}, another NPC or another mod keeps loaded.
 */
public final class ChunkTickets {

    private static final String MOD_ID = "storynpcs";

    private ChunkTickets() {}

    /** Nothing happens when it holds the chunk already. */
    static void hold(StoryNpcEntity npc, ServerLevel level, ChunkPos chunk) {
        ForgeChunkManager.forceChunk(level, MOD_ID, npc, chunk.x, chunk.z, true, false);
    }

    /** Nothing happens when it does not hold the chunk. */
    public static void letGo(StoryNpcEntity npc, ServerLevel level, ChunkPos chunk) {
        ForgeChunkManager.forceChunk(level, MOD_ID, npc, chunk.x, chunk.z, false, false);
    }
}
