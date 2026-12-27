package com.storynpcs.mixin.site;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.storynpcs.runtime.site.SiteSight;
import com.storynpcs.runtime.site.SiteView;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BiFunction;

/** Whoever sees a wall runs into it, and whoever sees none does not. */
@Mixin(BlockCollisions.class)
public class BlockCollisionsMixin {

    @Unique
    private @Nullable SiteView storynpcs$view;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void storynpcs$whoIsIt(CollisionGetter world, @Nullable Entity entity, AABB box, boolean onlySuffocating,
                                   BiFunction<?, ?, ?> result, CallbackInfo info) {
        storynpcs$view = SiteSight.of(entity);
    }

    @WrapOperation(method = "computeNext", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/BlockGetter;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState storynpcs$seen(BlockGetter chunk, BlockPos pos, Operation<BlockState> world) {
        BlockState seen = storynpcs$view == null ? null : storynpcs$view.at(pos);
        return seen == null ? world.call(chunk, pos) : seen;
    }
}
