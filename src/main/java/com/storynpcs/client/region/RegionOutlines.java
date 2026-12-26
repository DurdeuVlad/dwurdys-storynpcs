package com.storynpcs.client.region;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.item.RegionWandItem;
import com.storynpcs.network.ClientboundRegionShapesPayload;
import com.storynpcs.network.ClientboundRegionShapesPayload.Shape;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** Draws regions, and what is being marked, for an author with the region wand in hand. */
public final class RegionOutlines {

    private static final AtomicReference<List<Shape>> SHAPES = new AtomicReference<>(List.of());
    private static final int MARKED = 0xFFFFFF;
    /** Rings around an area, so that one from bottom to top is seen as more than four posts. */
    private static final int RING_EVERY = 8;
    private static final int RINGS_EACH_WAY = 3;

    private RegionOutlines() {}

    public static void show(ClientboundRegionShapesPayload payload) { SHAPES.set(payload.shapes()); }

    public static void clear() { SHAPES.set(List.of()); }

    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        var wand = RegionWandItem.held(mc.player);
        if (wand.isEmpty()) {
            if (!SHAPES.get().isEmpty()) clear();
            return;
        }
        var camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        var buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        for (Shape shape : SHAPES.get()) draw(pose, lines, shape.area(), shape.color(), camera.y);
        RegionWandItem.mark(wand).filter(mark ->
                mark.dimension().equals(mc.level.dimension().location().toString())).ifPresent(mark -> {
            RegionArea area = mark.area().orElseGet(() -> mark.to(
                    mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                            ? hit.getBlockPos() : mark.first()));
            draw(pose, lines, area, MARKED, camera.y);
        });
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }

    private static void draw(PoseStack pose, VertexConsumer lines, RegionArea area, int color, double eyes) {
        float red = (color >> 16 & 255) / 255F;
        float green = (color >> 8 & 255) / 255F;
        float blue = (color & 255) / 255F;
        var level = Minecraft.getInstance().level;
        double bottom = Math.max(area.y1(), level.getMinBuildHeight());
        double top = Math.min(area.y2() + 1.0, level.getMaxBuildHeight());
        AABB box = new AABB(area.x1(), bottom, area.z1(), area.x2() + 1.0, top, area.z2() + 1.0).inflate(0.01);
        LevelRenderer.renderLineBox(pose, lines, box, red, green, blue, 1.0F);
        int middle = Math.floorDiv((int) eyes, RING_EVERY);
        for (int ring = middle - RINGS_EACH_WAY; ring <= middle + RINGS_EACH_WAY; ring++) {
            double height = ring * RING_EVERY;
            if (height <= bottom || height >= top) continue;
            LevelRenderer.renderLineBox(pose, lines, box.minX, height, box.minZ, box.maxX, height, box.maxZ,
                    red, green, blue, 0.6F);
        }
    }
}
