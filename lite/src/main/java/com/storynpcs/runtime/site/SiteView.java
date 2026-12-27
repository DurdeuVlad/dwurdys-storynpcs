package com.storynpcs.runtime.site;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** What somebody sees instead of the world, which is nothing here: see {@link Sites}. */
public final class SiteView {
    private SiteView() {}

    public @Nullable BlockState at(BlockPos pos) { return null; }

    public @Nullable LookBlocks around(BlockPos pos) { return null; }

    public BlockGetter over(BlockGetter world) { return world; }
}
