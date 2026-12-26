package com.storynpcs.client.boss;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * The bubble around a boss that nothing hurts now. It has the pattern that players know from the
 * wither, and fits whatever the boss looks like.
 */
public final class BossShield {

    private static final ResourceLocation PATTERN = ResourceLocation.withDefaultNamespace("textures/entity/wither/wither_armor.png");
    private static final int ROUND = 20;
    private static final int UP = 10;
    /** Added to what is behind it, so darker is fainter. */
    private static final int COLOR = 0xFF7090B0;

    private BossShield() {}

    /** @param pose at the feet of the boss */
    public static void render(StoryNpcEntity boss, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        float moved = (boss.tickCount + partialTick) * 0.006F;
        VertexConsumer lines = buffers.getBuffer(RenderType.energySwirl(PATTERN, moved % 1, moved % 1));
        float wide = boss.getBbWidth() * 0.75F + 0.35F;
        float high = boss.getBbHeight() * 0.5F + 0.3F;
        PoseStack.Pose last = pose.last();
        float middle = boss.getBbHeight() * 0.5F;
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
                .setLight(LightTexture.FULL_BRIGHT).setNormal(pose, x, y, z);
    }
}
