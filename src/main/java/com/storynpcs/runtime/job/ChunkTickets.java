package com.storynpcs.runtime.job;

import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.common.world.chunk.TicketController;

/**
 * The chunks that an NPC with the CHUNK_LOADER job keeps loaded. Each NPC has a claim of its own, saved with
 * the world, so letting go never touches what {@code /forceload}, another NPC or another mod keeps loaded.
 */
public final class ChunkTickets {

    private static final TicketController CONTROLLER =
            new TicketController(ResourceLocation.fromNamespaceAndPath("storynpcs", "chunk_loader"));

    private ChunkTickets() {}

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener((RegisterTicketControllersEvent event) -> event.register(CONTROLLER));
    }

    /** Nothing happens when it holds the chunk already. */
    static void hold(StoryNpcEntity npc, ServerLevel level, ChunkPos chunk) {
        CONTROLLER.forceChunk(level, npc, chunk.x, chunk.z, true, false);
    }

    /** Nothing happens when it does not hold the chunk. */
    public static void letGo(StoryNpcEntity npc, ServerLevel level, ChunkPos chunk) {
        CONTROLLER.forceChunk(level, npc, chunk.x, chunk.z, false, false);
    }
}
