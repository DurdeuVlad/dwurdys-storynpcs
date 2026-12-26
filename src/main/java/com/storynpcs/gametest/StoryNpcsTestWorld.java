package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import net.minecraft.Util;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestBatch;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestRegistry;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import org.objectweb.asm.Type;

import java.lang.reflect.Field;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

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

    /** Makes no tests itself: it runs while the tests are being registered, and puts the wait before every batch. */
    @GameTestGenerator
    public static Collection<TestFunction> waitBeforeEveryBatch() throws ReflectiveOperationException {
        Field field = GameTestRegistry.class.getDeclaredField("BEFORE_BATCH_FUNCTIONS");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        var before = (Map<String, Consumer<ServerLevel>>) field.get(null);
        Type test = Type.getType(GameTest.class);
        ModList.get().getModFileById(StoryNpcs.MOD_ID).getFile().getScanResult().getAnnotations().stream()
                .filter(found -> found.annotationType().equals(test))
                .map(found -> (String) found.annotationData().getOrDefault("batch", GameTestBatch.DEFAULT_BATCH_NAME))
                .forEach(batch -> before.put(batch, StoryNpcsTestWorld::wake));
        return List.of();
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
