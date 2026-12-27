package com.storynpcs.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.storynpcs.client.title.TitlePlates;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Shows the title of a player whenever, and only when, their name is seen: the one of the game, or the
 * floating text that a server mod put in its place. The events for name tags cannot tell that: they are
 * asked before the game decides, and another mod can still say no.
 */
@Mixin(EntityRenderer.class)
abstract class AvatarNameMixin {

    private static final String SUBMIT = "submitNameDisplay(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;I)V";

    @Unique
    private boolean storynpcs$nameShown;

    @Inject(method = SUBMIT, at = @At("HEAD"))
    private void storynpcs$beforeName(EntityRenderState state, PoseStack pose, SubmitNodeCollector collector,
                                      CameraRenderState camera, int offset, CallbackInfo info) {
        storynpcs$nameShown = false;
    }

    // The first one is the score below the name. The pose is still raised above it.
    @Inject(method = SUBMIT, at = @At(value = "INVOKE", ordinal = 1, shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitNameTag(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/phys/Vec3;ILnet/minecraft/network/chat/Component;ZIDLnet/minecraft/client/renderer/state/level/CameraRenderState;)V"))
    private void storynpcs$titleAboveName(EntityRenderState state, PoseStack pose, SubmitNodeCollector collector,
                                          CameraRenderState camera, int offset, CallbackInfo info) {
        storynpcs$nameShown = true;
        TitlePlates.submit(state, pose, collector, camera, offset);
    }

    @Inject(method = SUBMIT, at = @At("TAIL"))
    private void storynpcs$titleWithoutName(EntityRenderState state, PoseStack pose, SubmitNodeCollector collector,
                                            CameraRenderState camera, int offset, CallbackInfo info) {
        if (!storynpcs$nameShown) TitlePlates.submitWithoutName(state, pose, collector, camera);
    }
}
