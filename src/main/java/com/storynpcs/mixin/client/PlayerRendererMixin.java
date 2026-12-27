package com.storynpcs.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.storynpcs.client.title.TitlePlates;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Shows the title of a player whenever, and only when, their name is seen: the one of the game, or the
 * floating text that a server mod put in its place. The event for name tags cannot tell that: it is
 * asked before the game decides, and another mod can still say no.
 *
 * <p>Every method is named twice: as in the development game and as in a real Forge game, see SituationalMusicMixin.
 */
@Mixin(PlayerRenderer.class)
abstract class PlayerRendererMixin {

    private static final String RENDER = "(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";
    private static final String NAME_TAG = "(Lnet/minecraft/client/player/AbstractClientPlayer;Lnet/minecraft/network/chat/Component;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";
    private static final String POSE = "Lcom/mojang/blaze3d/vertex/PoseStack;";

    @Unique
    private boolean storynpcs$nameShown;

    @Inject(method = {"render" + RENDER, "m_7392_" + RENDER}, at = @At("HEAD"), remap = false)
    private void storynpcs$beforeName(AbstractClientPlayer player, float yaw, float partialTick, PoseStack pose,
                                      MultiBufferSource buffer, int light, CallbackInfo info) {
        storynpcs$nameShown = false;
    }

    @Inject(method = {"render" + RENDER, "m_7392_" + RENDER}, at = @At("TAIL"), remap = false)
    private void storynpcs$titleWithoutName(AbstractClientPlayer player, float yaw, float partialTick, PoseStack pose,
                                            MultiBufferSource buffer, int light, CallbackInfo info) {
        if (!storynpcs$nameShown) TitlePlates.drawAboveReplacedName(player, pose, buffer, light, partialTick);
    }

    // The pose is popped after the last line; until then it is raised above a score below the name.
    @Inject(method = {"renderNameTag" + NAME_TAG, "m_7649_" + NAME_TAG}, remap = false,
            at = {@At(value = "INVOKE", target = POSE + "popPose()V", remap = false),
                    @At(value = "INVOKE", target = POSE + "m_85849_()V", remap = false)})
    private void storynpcs$drawTitle(AbstractClientPlayer player, Component name, PoseStack pose,
                                     MultiBufferSource buffer, int light, CallbackInfo info) {
        storynpcs$nameShown = true;
        TitlePlates.draw(player, pose, buffer, light);
    }
}
