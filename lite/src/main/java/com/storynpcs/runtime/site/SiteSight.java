package com.storynpcs.runtime.site;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.jetbrains.annotations.Nullable;

/** Everybody goes by the world here, see {@link Sites}. */
public final class SiteSight {
    private SiteSight() {}

    public static @Nullable SiteView of(@Nullable Entity entity) { return null; }

    public static BlockGetter blocks(Entity entity) { return entity.level(); }
}
