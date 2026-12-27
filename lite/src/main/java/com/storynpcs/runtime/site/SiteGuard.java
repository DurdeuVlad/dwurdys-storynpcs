package com.storynpcs.runtime.site;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;

/** Nobody sees a look here, see {@link Sites}, so there is nothing to guard. */
public final class SiteGuard {
    public SiteGuard(Sites sites) {}

    public void register(IEventBus bus) {}

    public static void open(Sites sites, LivingEntity who, LookBlocks look, BlockPos pos, BlockState state, boolean open) {}
}
