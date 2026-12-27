package com.storynpcs.mixin.site;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.storynpcs.runtime.site.SiteSight;
import com.storynpcs.runtime.site.SiteView;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The window of a work table in a look stays open. */
@Mixin(AbstractContainerMenu.class)
public abstract class AbstractContainerMenuSiteMixin {

    @ModifyReturnValue(method = "stillValid(Lnet/minecraft/world/inventory/ContainerLevelAccess;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/block/Block;)Z",
            at = @At("RETURN"))
    private static boolean storynpcs$stillThere(boolean isThere, ContainerLevelAccess access, Player player, Block block) {
        SiteView view = isThere ? null : SiteSight.of(player);
        return view == null ? isThere : access.evaluate((level, pos) -> view.at(pos) != null && view.at(pos).is(block)
                && player.isWithinBlockInteractionRange(pos, 4.0), false);
    }
}
