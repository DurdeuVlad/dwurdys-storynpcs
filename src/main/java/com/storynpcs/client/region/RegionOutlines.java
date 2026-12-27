package com.storynpcs.client.region;

import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.item.RegionWandItem;
import com.storynpcs.network.ClientboundRegionShapesPayload;
import com.storynpcs.network.ClientboundRegionShapesPayload.Shape;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** Draws regions, and what is being marked, for an author with the region wand in hand. */
public final class RegionOutlines {

    private static final AtomicReference<List<Shape>> SHAPES = new AtomicReference<>(List.of());
    private static final int MARKED = 0xFFFFFF;
    /** Rings around an area, so that one from bottom to top is seen as more than four posts. */
    private static final int RING_EVERY = 8;
    private static final int RINGS_EACH_WAY = 3;
    private static final int RING_ALPHA = 153;
    private static final float LINE_WIDTH = 2.0F;

    private RegionOutlines() {}

    public static void show(ClientboundRegionShapesPayload payload) { SHAPES.set(payload.shapes()); }

    public static void clear() { SHAPES.set(List.of()); }

    public static void onSubmitGeometry(SubmitCustomGeometryEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        var wand = RegionWandItem.held(mc.player);
        if (wand.isEmpty()) {
            if (!SHAPES.get().isEmpty()) clear();
            return;
        }
        double eyes = event.getLevelRenderState().cameraRenderState.pos.y;
        for (Shape shape : SHAPES.get()) draw(shape.area(), shape.color(), eyes);
        RegionWandItem.mark(wand).filter(mark ->
                mark.dimension().equals(mc.level.dimension().identifier().toString())).ifPresent(mark -> {
            RegionArea area = mark.area().orElseGet(() -> mark.to(
                    mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                            ? hit.getBlockPos() : mark.first()));
            draw(area, MARKED, eyes);
        });
    }

    private static void draw(RegionArea area, int color, double eyes) {
        var level = Minecraft.getInstance().level;
        double bottom = Math.max(area.y1(), level.getMinY());
        double top = Math.min(area.y2() + 1.0, level.getMaxY() + 1.0);
        AABB box = new AABB(area.x1(), bottom, area.z1(), area.x2() + 1.0, top, area.z2() + 1.0).inflate(0.01);
        Gizmos.cuboid(box, GizmoStyle.stroke(ARGB.opaque(color), LINE_WIDTH));
        GizmoStyle fainter = GizmoStyle.stroke(ARGB.color(RING_ALPHA, color), LINE_WIDTH);
        int middle = Math.floorDiv((int) eyes, RING_EVERY);
        for (int ring = middle - RINGS_EACH_WAY; ring <= middle + RINGS_EACH_WAY; ring++) {
            double height = ring * RING_EVERY;
            if (height <= bottom || height >= top) continue;
            Gizmos.rect(new Vec3(box.minX, height, box.minZ), new Vec3(box.maxX, height, box.minZ),
                    new Vec3(box.maxX, height, box.maxZ), new Vec3(box.minX, height, box.maxZ), fainter);
        }
    }
}
