package com.storynpcs.mixin.site;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.storynpcs.runtime.site.SiteSight;
import com.storynpcs.runtime.site.SiteView;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Ladders, water, webs and the walls that nobody should suffocate in, as the entity sees them. */
@Mixin(Entity.class)
public abstract class EntitySiteMixin {

    private static final String BLOCK =
            "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;";

    @WrapOperation(method = {"getInBlockState", "getOnPos(F)Lnet/minecraft/core/BlockPos;", "getBlockJumpFactor",
            "getBlockSpeedFactor", "getPrimaryStepSoundBlockPos"},
            at = @At(value = "INVOKE", target = BLOCK))
    private BlockState storynpcs$seen(Level level, BlockPos pos, Operation<BlockState> world) {
        SiteView view = SiteSight.of((Entity) (Object) this);
        BlockState seen = view == null ? null : view.at(pos);
        return seen == null ? world.call(level, pos) : seen;
    }

    /** Which block the feet are on, for the sound of steps. What it falls on, in {@code move}, stays as it is. */
    @WrapOperation(method = "applyMovementEmissionAndPlaySound", at = @At(value = "INVOKE", target = BLOCK))
    private BlockState storynpcs$under(Level level, BlockPos pos, Operation<BlockState> world) {
        SiteView view = SiteSight.of((Entity) (Object) this);
        BlockState seen = view == null ? null : view.at(pos);
        return seen == null ? world.call(level, pos) : seen;
    }

    @WrapMethod(method = "vibrationAndSoundEffectsFromBlock")
    private boolean storynpcs$step(BlockPos pos, BlockState state, boolean sounds, boolean events, Vec3 moved, Operation<Boolean> game) {
        SiteView view = SiteSight.of((Entity) (Object) this);
        BlockState seen = view == null ? null : view.at(pos);
        return game.call(pos, seen == null ? state : seen, sounds, events, moved);
    }

    /** The game asks inside a lambda, whose number may change from one build of it to the next. */
    @WrapOperation(method = "/^lambda\\$checkInsideBlocks\\$\\d+$/", at = @At(value = "INVOKE", target = BLOCK))
    private BlockState storynpcs$touched(Level level, BlockPos pos, Operation<BlockState> world) {
        Entity self = (Entity) (Object) this;
        return SiteSight.of(self) == null ? world.call(level, pos) : SiteSight.touched(self, level, pos);
    }

    @WrapMethod(method = "isInWall")
    private boolean storynpcs$isInWall(Operation<Boolean> world) {
        Entity self = (Entity) (Object) this;
        SiteView view = SiteSight.of(self);
        if (view == null) return world.call();
        if (self.noPhysics) return false;
        double width = self.getBbWidth() * 0.8F;
        AABB head = AABB.ofSize(self.getEyePosition(), width, 1.0E-6, width);
        BlockGetter seen = view.over(self.level());
        return BlockPos.betweenClosedStream(head).anyMatch(pos -> {
            BlockState state = seen.getBlockState(pos);
            return !state.isAir() && state.isSuffocating(seen, pos) && Shapes.joinIsNotEmpty(
                    state.getCollisionShape(seen, pos).move(pos.getX(), pos.getY(), pos.getZ()), Shapes.create(head), BooleanOp.AND);
        });
    }
}
