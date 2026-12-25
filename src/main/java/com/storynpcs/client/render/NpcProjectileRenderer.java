package com.storynpcs.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.storynpcs.entity.NpcProjectileEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ArrowRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.TippableArrowRenderer;
import net.minecraft.client.renderer.entity.state.ArrowRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;

/**
 * Projectile renderer for the authored ranged contract: an authored
 * PROJECTILE equipment item renders as its billboarded item sprite (P3-4),
 * otherwise the default arrow model is used.
 */
public class NpcProjectileRenderer
        extends ArrowRenderer<NpcProjectileEntity, NpcProjectileRenderer.NpcProjectileRenderState> {

    /** An arrow, or the item shown in its place when that is not empty. */
    public static class NpcProjectileRenderState extends ArrowRenderState {
        final ItemStackRenderState item = new ItemStackRenderState();
    }

    private final ItemModelResolver itemModels;

    public NpcProjectileRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.itemModels = context.getItemModelResolver();
    }

    @Override
    public NpcProjectileRenderState createRenderState() {
        return new NpcProjectileRenderState();
    }

    @Override
    public void extractRenderState(NpcProjectileEntity entity, NpcProjectileRenderState state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        // An empty stack clears the item, so the arrow shows.
        itemModels.updateForNonLiving(state.item, entity.getAuthoredItem(), ItemDisplayContext.GROUND, entity);
    }

    @Override
    public void submit(NpcProjectileRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
                       CameraRenderState camera) {
        if (state.item.isEmpty()) {
            super.submit(state, poseStack, collector, camera);
            return;
        }
        poseStack.pushPose();
        // Billboard the authored item to the camera, like a thrown item.
        poseStack.mulPose(camera.orientation);
        state.item.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        poseStack.popPose();
    }

    @Override
    protected Identifier getTextureLocation(NpcProjectileRenderState state) {
        return TippableArrowRenderer.NORMAL_ARROW_LOCATION;
    }
}
