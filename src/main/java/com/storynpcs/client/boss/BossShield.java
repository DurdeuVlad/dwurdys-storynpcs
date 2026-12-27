package com.storynpcs.client.boss;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;

/**
 * The bubble around a boss that nothing hurts now. It has the pattern that players know from the
 * wither, and fits whatever the boss looks like.
 */
public final class BossShield {

    private static final Identifier PATTERN = Identifier.withDefaultNamespace("textures/entity/wither/wither_armor.png");
    private static final int ROUND = 20;
    private static final int UP = 10;
    /** Added to what is behind it, so darker is fainter. */
    private static final int COLOR = 0xFF7090B0;

    private BossShield() {}

    /** @param pose at the feet of the boss */
    public static void submit(EntityRenderState boss, PoseStack pose, SubmitNodeCollector collector) {
        float moved = boss.ageInTicks * 0.006F % 1;
        float wide = boss.boundingBoxWidth * 0.75F + 0.35F;
        float high = boss.boundingBoxHeight * 0.5F + 0.3F;
        float middle = boss.boundingBoxHeight * 0.5F;
        collector.submitCustomGeometry(pose, RenderTypes.energySwirl(PATTERN, moved, moved),
                (last, lines) -> draw(last, lines, wide, high, middle));
    }

    private static void draw(PoseStack.Pose last, VertexConsumer lines, float wide, float high, float middle) {
        for (int up = 0; up < UP; up++) {
            for (int round = 0; round < ROUND; round++) {
                point(lines, last, up, round, wide, high, middle);
                point(lines, last, up, round + 1, wide, high, middle);
                point(lines, last, up + 1, round + 1, wide, high, middle);
                point(lines, last, up + 1, round, wide, high, middle);
            }
        }
    }

    private static void point(VertexConsumer lines, PoseStack.Pose pose, int up, int round, float wide, float high, float middle) {
        double lift = Math.PI * up / UP - Math.PI / 2;
        double turn = 2 * Math.PI * round / ROUND;
        float x = (float) (Math.cos(lift) * Math.cos(turn));
        float y = (float) Math.sin(lift);
        float z = (float) (Math.cos(lift) * Math.sin(turn));
        lines.addVertex(pose, x * wide, y * high + middle, z * wide).setColor(COLOR)
                .setUv(2F * round / ROUND, 1F * up / UP).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose, x, y, z);
    }
}
