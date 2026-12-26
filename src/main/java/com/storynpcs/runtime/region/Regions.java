package com.storynpcs.runtime.region;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.level.LevelRange;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.Optional;

/** The regions of the world, by place. */
public final class Regions {

    private final StoryNpcs mod;

    public Regions(StoryNpcs mod) {
        this.mod = mod;
    }

    /** The levels that NPCs have at a place; empty where no region says any. */
    public Optional<LevelRange> levelsAt(Level level, BlockPos place) {
        return Optional.empty();
    }
}
