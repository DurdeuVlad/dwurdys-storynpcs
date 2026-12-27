package com.storynpcs.mixin.site;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.storynpcs.runtime.site.SiteSight;
import com.storynpcs.runtime.site.SiteView;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;

/** Nobody is kicked for flying who stands on a floor that others do not see. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerSiteMixin {

    @WrapMethod(method = "noBlocksAround")
    private boolean storynpcs$noBlocksAround(Entity entity, Operation<Boolean> world) {
        SiteView view = SiteSight.of(entity);
        return view == null ? world.call(entity) : view.over(entity.level())
                .getBlockStates(entity.getBoundingBox().inflate(0.0625).expandTowards(0.0, -0.55, 0.0))
                .allMatch(BlockBehaviour.BlockStateBase::isAir);
    }
}
