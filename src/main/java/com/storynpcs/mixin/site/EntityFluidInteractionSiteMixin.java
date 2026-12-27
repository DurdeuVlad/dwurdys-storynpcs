package com.storynpcs.mixin.site;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.storynpcs.runtime.site.SiteSight;
import com.storynpcs.runtime.site.SiteView;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityFluidInteraction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Whoever sees water swims in it, and whoever sees none walks where it is. */
@Mixin(EntityFluidInteraction.class)
public abstract class EntityFluidInteractionSiteMixin {

    /** With either of two parameters: NeoForge has changed the second one between its builds for this version of the game. */
    private static final String UPDATE = "update*";

    /** The game does not look any further where the world has no fluid at all, but a look may have some. */
    @WrapOperation(method = UPDATE, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/EntityFluidInteraction;hasFluidAndLoaded(Lnet/minecraft/world/level/Level;IIIIII)Z"))
    private boolean storynpcs$mayHaveFluid(Level level, int x0, int y0, int z0, int x1, int y1, int z1, Operation<Boolean> world,
                                           @Local(argsOnly = true) Entity entity) {
        return world.call(level, x0, y0, z0, x1, y1, z1)
                || SiteSight.of(entity) != null && level.hasChunksAt(x0, z0, x1, z1);
    }

    @WrapOperation(method = UPDATE, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/BlockGetter;getFluidState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"))
    private FluidState storynpcs$fluid(BlockGetter level, BlockPos pos, Operation<FluidState> world, @Local(argsOnly = true) Entity entity) {
        SiteView view = SiteSight.of(entity);
        BlockState seen = view == null ? null : view.at(pos);
        return seen == null ? world.call(level, pos) : seen.getFluidState();
    }

    /** How deep it is depends on the block above. */
    @WrapOperation(method = UPDATE, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/material/FluidState;getHeight(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)F"))
    private float storynpcs$height(FluidState fluid, BlockGetter level, BlockPos pos, Operation<Float> game,
                                   @Local(argsOnly = true) Entity entity) {
        SiteView view = SiteSight.of(entity);
        return game.call(fluid, view == null ? level : view.over(level), pos);
    }

    /** Where it flows depends on the blocks around. */
    @WrapOperation(method = UPDATE, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/material/FluidState;getFlow(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 storynpcs$flow(FluidState fluid, BlockGetter level, BlockPos pos, Operation<Vec3> game,
                                @Local(argsOnly = true) Entity entity) {
        SiteView view = SiteSight.of(entity);
        return game.call(fluid, view == null ? level : view.over(level), pos);
    }
}
