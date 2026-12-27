package com.storynpcs.runtime.site;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.HoneyBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** What an entity runs into, stands on and swims in, by what it sees. Used where the game asks the world. */
public final class SiteSight {

    private SiteSight() {}

    /** Null for whoever goes by the world itself, which is nearly everybody. */
    public static @Nullable SiteView of(@Nullable Entity entity) {
        if (entity instanceof SeesSites somebody) return somebody.storynpcs$siteView();
        if (entity == null || entity.level().isClientSide()) return null;
        // An arrow, a dropped item: they fly and lie where their owner sees them.
        if (entity instanceof TraceableEntity thrown) {
            return thrown.getOwner() instanceof SeesSites owner ? owner.storynpcs$siteView() : null;
        }
        return entity.isVehicle() && entity.getFirstPassenger() instanceof SeesSites rider ? rider.storynpcs$siteView() : null;
    }

    /** The blocks around an entity as it sees them. */
    public static BlockGetter blocks(Entity entity) {
        SiteView view = of(entity);
        return view == null ? entity.level() : view.over(entity.level());
    }

    /**
     * The block whose touch an entity feels. A block of a look only burns, stings or slows: whatever else a
     * block does to those inside it, such as to grow, to fire or to teleport, it would do in the world.
     * Its water puts out a fire and its lava starts one.
     */
    public static BlockState touched(Entity entity, Level world, BlockPos pos) {
        SiteView view = of(entity);
        BlockState seen = view == null ? null : view.at(pos);
        if (seen == null) return world.getBlockState(pos);
        Block block = seen.getBlock();
        return block instanceof BaseFireBlock || block instanceof CampfireBlock || block instanceof CactusBlock
                || block instanceof SweetBerryBushBlock || block instanceof WebBlock || block instanceof HoneyBlock
                ? seen : seen.getFluidState().createLegacyBlock();
    }
}
