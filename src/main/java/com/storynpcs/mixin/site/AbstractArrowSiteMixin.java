package com.storynpcs.mixin.site;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.storynpcs.runtime.site.SiteSight;
import com.storynpcs.runtime.site.SiteView;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** An arrow sticks in the walls that its archer sees, and flies through the others. */
@Mixin(AbstractArrow.class)
public abstract class AbstractArrowSiteMixin {

    @WrapOperation(method = {"tick", "onHitBlock"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState storynpcs$seen(Level level, BlockPos pos, Operation<BlockState> world) {
        SiteView view = SiteSight.of((AbstractArrow) (Object) this);
        BlockState seen = view == null ? null : view.at(pos);
        return seen == null ? world.call(level, pos) : seen;
    }

    /** Whether it still has something to stick in: the game asks for nobody in particular, and the arrow slid down the wall. */
    @WrapOperation(method = "shouldFall", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;noCollision(Lnet/minecraft/world/phys/AABB;)Z"))
    private boolean storynpcs$sticks(Level level, AABB around, Operation<Boolean> world) {
        AbstractArrow self = (AbstractArrow) (Object) this;
        return SiteSight.of(self) == null ? world.call(level, around) : level.noCollision(self, around);
    }
}
