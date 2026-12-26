package com.storynpcs.runtime.job;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Work that an NPC does by hand, block by block. {@link NpcWorker} asks what
 * comes next, brings the NPC there and lets it work at the pace of the job.
 */
interface NpcWork {

    /** The block to work on next, or {@code null} if there is nothing to do for now. Cheap to call often. */
    @Nullable
    BlockPos next(long now);

    /** Blocks with the same number are worked on from the same place. */
    long place(BlockPos target);

    /** Whether the NPC can work on it from where it stands. */
    boolean isInReach(BlockPos target);

    /** Free places to stand on while working on it, the best one first. */
    List<BlockPos> standsFor(BlockPos target);

    /** Does one swing of work on it. @return ticks until the next swing */
    int work(BlockPos target, long now);

    /** Goes on with the work without walking, for NPCs that can't. Called every {@code ticks} ticks. */
    void workInPlace(int ticks, long now);

    /** Where the NPC waits for more work. @param post where it stood before it began */
    BlockPos restingPlace(BlockPos post);

    /** Something else needs the NPC for now, such as a fight. */
    default void pause() {}

    /** The NPC stops working or leaves the world. */
    default void close() {}
}
