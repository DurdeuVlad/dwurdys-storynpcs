package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import net.minecraft.Util;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.gametest.GameTestHolder;

/**
 * Waits before each batch until the chunks of its tests run. Minecraft 1.20.1
 * starts the tests at once, while some of their chunks are still asleep:
 * entities added there exist but no search finds them. Later versions wait on
 * their own.
 */
@GameTestHolder(StoryNpcs.MOD_ID)
public final class StoryNpcsTestWorld {

    private static final long PATIENCE_MS = 60_000;

    private StoryNpcsTestWorld() {}

    @BeforeBatch(batch = "defaultBatch")
    public static void wakeDefault(ServerLevel level) {
        wake(level);
    }

    @BeforeBatch(batch = "quickstart")
    public static void wakeQuickstart(ServerLevel level) {
        wake(level);
    }

    @BeforeBatch(batch = "builder")
    public static void wakeBuilder(ServerLevel level) {
        wake(level);
    }

    private static void wake(ServerLevel level) {
        long until = Util.getMillis() + PATIENCE_MS;
        while (!level.getForcedChunks().longStream().allMatch(chunk -> awake(level, chunk))) {
            if (Util.getMillis() > until) {
                throw new IllegalStateException("test chunks never woke up");
            }
            // Loading needs all three: chunk work, the server's own queue (it
            // reads the entities) and a level tick, which takes them in.
            while (level.getChunkSource().pollTask()) {
                // more chunk work may be ready
            }
            long pause = Util.getMillis() + 5;
            level.getServer().managedBlock(() -> Util.getMillis() > pause);
            level.tick(() -> true);
        }
    }

    /** Do ticks and entity searches work in this chunk? */
    static boolean awake(ServerLevel level, long chunk) {
        return level.areEntitiesLoaded(chunk) && level.getChunkSource().isPositionTicking(chunk);
    }

    static boolean awake(ServerLevel level, ChunkPos chunk) {
        return awake(level, chunk.toLong());
    }
}
