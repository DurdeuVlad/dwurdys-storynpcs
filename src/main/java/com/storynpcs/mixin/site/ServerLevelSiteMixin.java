package com.storynpcs.mixin.site;

import com.storynpcs.runtime.site.SiteSight;
import com.storynpcs.runtime.site.SiteView;
import java.util.function.Supplier;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.WritableLevelData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import org.spongepowered.asm.mixin.Mixin;

/** What stops a look, an arrow or a bucket is what its owner sees. */
@Mixin(ServerLevel.class)
public abstract class ServerLevelSiteMixin extends Level {

    private ServerLevelSiteMixin(WritableLevelData data, ResourceKey<Level> dimension, RegistryAccess registries,
                                 Holder<DimensionType> type, Supplier<ProfilerFiller> profiler, boolean isClientSide,
                                 boolean isDebug, long biomeZoomSeed, int maxChainedNeighborUpdates) {
        super(data, dimension, registries, type, profiler, isClientSide, isDebug, biomeZoomSeed, maxChainedNeighborUpdates);
    }

    // Called on the class, not on the interface that has it: Mixin 0.8.5 mixes up the two, and the game stops at the first look.
    @Override
    public BlockHitResult clip(ClipContext context) {
        SiteView view = context.collisionContext instanceof EntityCollisionContext of ? SiteSight.of(of.getEntity()) : null;
        return view == null ? super.clip(context) : view.over(this).clip(context);
    }
}
