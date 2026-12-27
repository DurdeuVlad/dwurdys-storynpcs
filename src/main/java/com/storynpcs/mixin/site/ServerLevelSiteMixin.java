package com.storynpcs.mixin.site;

import com.storynpcs.runtime.site.SiteSight;
import com.storynpcs.runtime.site.SiteView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import org.spongepowered.asm.mixin.Mixin;

/** What stops a look, an arrow or a bucket is what its owner sees. */
@Mixin(ServerLevel.class)
public abstract class ServerLevelSiteMixin implements LevelAccessor {

    @Override
    public BlockHitResult clip(ClipContext context) {
        SiteView view = context.collisionContext instanceof EntityCollisionContext of ? SiteSight.of(of.getEntity()) : null;
        return view == null ? LevelAccessor.super.clip(context) : view.over(this).clip(context);
    }
}
