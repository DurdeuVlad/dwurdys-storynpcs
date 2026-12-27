package com.storynpcs.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.storynpcs.client.title.TitlePlates;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Shows the title of a player whenever, and only when, the game shows their name. The event for
 * name tags cannot tell that: it is asked before the game decides, and another mod can still say no.
 */
@Mixin(PlayerRenderer.class)
abstract class PlayerRendererMixin {

    // The pose is popped after the last line; until then it is raised above a score below the name.
    @Inject(method = "renderNameTag(Lnet/minecraft/client/player/AbstractClientPlayer;Lnet/minecraft/network/chat/Component;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IF)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V"))
    private void storynpcs$drawTitle(AbstractClientPlayer player, Component name, PoseStack pose,
                                     MultiBufferSource buffer, int light, float partialTick, CallbackInfo info) {
        TitlePlates.draw(player, pose, buffer, light, partialTick);
    }
}
