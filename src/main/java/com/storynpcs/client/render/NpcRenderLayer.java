package com.storynpcs.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.storynpcs.domain.npc.DisplayProjection;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

/**
 * Display-projection layer pass for story NPCs (P3-1): renders the
 * authored cloak texture as a slightly-inflated tinted overlay and the authored
 * glow texture as a fullbright additive pass. Both passes come straight from
 * the entity's cached {@link DisplayProjection}: invalid assets already fell
 * back or disabled themselves during resolution, so this layer never parses
 * raw strings and never throws into the render path.
 */
public class NpcRenderLayer extends RenderLayer<NpcRenderState, EntityModel<NpcRenderState>> {

    /** Vanilla "jacket" inflation factor for overlay passes. */
    private static final float OVERLAY_INFLATION = 1.0625f;
    /** Passes are drawn after the body (0), the cloak below the overlay. */
    private static final int CLOAK_ORDER = 1;
    private static final int OVERLAY_ORDER = 2;
    private static final int WHITE = 0xFFFFFFFF;

    public NpcRenderLayer(RenderLayerParent<NpcRenderState, EntityModel<NpcRenderState>> parent) {
        super(parent);
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light,
                       NpcRenderState state, float yRot, float xRot) {
        DisplayProjection projection = state.projection;
        if (projection == null || !projection.showLayers()) return;

        // Tinted cloak overlay: the authored cloak texture applied over the
        // whole humanoid model at jacket inflation. Tint multiplies the pass,
        // matching the target's colored-cloak behavior.
        if (projection.cloakTexture() != null) {
            Identifier texture = Identifier.parse(projection.cloakTexture().toString());
            poseStack.pushPose();
            poseStack.scale(OVERLAY_INFLATION, OVERLAY_INFLATION, OVERLAY_INFLATION);
            submitPass(poseStack, collector, light, state, RenderTypes.entityCutout(texture),
                    0xFF000000 | (projection.tint() & 0xFFFFFF), CLOAK_ORDER);
            poseStack.popPose();
        }

        // Overlay texture: eyes and other details on top of the skin. With
        // "overlay glow" on it ignores scene lighting, otherwise it is lit normally.
        if (projection.glowTexture() != null) {
            Identifier texture = Identifier.parse(projection.glowTexture().toString());
            submitPass(poseStack, collector, light, state, projection.overlayGlowing()
                    ? RenderTypes.eyes(texture) : RenderTypes.entityTranslucent(texture), WHITE, OVERLAY_ORDER);
        }
    }

    private void submitPass(PoseStack poseStack, SubmitNodeCollector collector, int light, NpcRenderState state,
                            RenderType type, int color, int order) {
        collector.order(order).submitModel(this.getParentModel(), state, poseStack, type, light,
                LivingEntityRenderer.getOverlayCoords(state, 0.0f), color, null, state.outlineColor, null);
    }
}
