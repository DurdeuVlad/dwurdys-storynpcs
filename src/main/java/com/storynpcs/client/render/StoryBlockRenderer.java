package com.storynpcs.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.storynpcs.block.BlockOutline;
import com.storynpcs.block.StoryBlockEntity;
import com.storynpcs.block.StoryBlocks;
import com.storynpcs.command.OpLevel;
import com.storynpcs.item.StoryNpcsItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.jspecify.annotations.Nullable;

/**
 * Shows an author what a block has to do with, and the blocks that nobody
 * else sees, as long as the block's item or the NPC wand is in a hand.
 */
public class StoryBlockRenderer<E extends StoryBlockEntity<?>>
        implements BlockEntityRenderer<E, StoryBlockRenderer.Shown> {

    /** What is seen of one block in one frame. */
    public static final class Shown extends BlockEntityRenderState {
        final BlockModelRenderState model = new BlockModelRenderState();
        @Nullable BlockOutline outline;
    }

    static final BlockDisplayContext DISPLAY = BlockDisplayContext.create();

    /** Lines of a ball's circles. */
    private static final int SEGMENTS = 48;
    private static final int VIEW_DISTANCE = 128;
    /** With the wand all blocks show themselves, but only what is this near shows its space too. */
    private static final double OUTLINES_WITH_WAND = 24;
    private static final int LINE_COLOR = 0xFF38BDF7;
    private static final float LINE_WIDTH = 2.0F;

    private final BlockModelResolver models;

    protected StoryBlockRenderer(BlockEntityRendererProvider.Context context) {
        this.models = context.blockModelResolver();
    }

    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(StoryBlocks.REDSTONE_ENTITY.get(), StoryBlockRenderer::new);
        event.registerBlockEntityRenderer(StoryBlocks.BORDER_ENTITY.get(), StoryBlockRenderer::new);
        event.registerBlockEntityRenderer(StoryBlocks.LOCATION_ENTITY.get(), StoryBlockRenderer::new);
        event.registerBlockEntityRenderer(StoryBlocks.COPY_ENTITY.get(), StoryBlockRenderer::new);
        event.registerBlockEntityRenderer(StoryBlocks.BUILDER_ENTITY.get(), StoryBlockRenderer::new);
        event.registerBlockEntityRenderer(StoryBlocks.SCRIPTED_ENTITY.get(), LookRenderer::new);
        event.registerBlockEntityRenderer(StoryBlocks.DOOR_ENTITY.get(), LookRenderer::new);
        event.registerBlockEntityRenderer(StoryBlocks.RANKING_ENTITY.get(), RankingBoardRenderer::new);
    }

    private static boolean isAuthor(LocalPlayer player) { return player != null && OpLevel.has(player, 2); }

    private static boolean holds(LocalPlayer player, ItemLike item) {
        return player.isHolding(item.asItem());
    }

    @Override
    public Shown createRenderState() { return new Shown(); }

    @Override
    public void extractRenderState(E block, Shown shown, float partialTick, Vec3 camera,
                                   ModelFeatureRenderer.@Nullable CrumblingOverlay breaking) {
        BlockEntityRenderer.super.extractRenderState(block, shown, partialTick, camera, breaking);
        shown.model.clear();
        shown.outline = null;
        BlockState state = block.getBlockState();
        LocalPlayer player = Minecraft.getInstance().player;
        if (!isAuthor(player)) return;
        boolean ownItem = holds(player, state.getBlock());
        if (!ownItem && !holds(player, StoryNpcsItems.NPC_WAND.get())) return;
        // The world leaves out blocks that are invisible.
        if (state.getRenderShape() == RenderShape.INVISIBLE) models.update(shown.model, state, DISPLAY);
        if (ownItem || block.getBlockPos().closerToCenterThan(player.position(), OUTLINES_WITH_WAND)) {
            shown.outline = block.outline();
        }
    }

    @Override
    public void submit(Shown shown, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        shown.model.submit(pose, collector, shown.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        if (shown.outline == null) return;
        AABB box = shown.outline.box().move(shown.blockPos);
        if (shown.outline.round()) drawBall(box);
        else Gizmos.cuboid(box, GizmoStyle.stroke(LINE_COLOR, LINE_WIDTH));
    }

    /** Three circles, one for each direction to look from. */
    private static void drawBall(AABB box) {
        Vec3 middle = box.getCenter();
        double radius = box.getXsize() / 2;
        for (int plane = 0; plane < 3; plane++) {
            Vec3 before = onCircle(plane, 0, radius);
            for (int i = 1; i <= SEGMENTS; i++) {
                Vec3 next = onCircle(plane, 2 * Math.PI * i / SEGMENTS, radius);
                Gizmos.line(middle.add(before), middle.add(next), LINE_COLOR, LINE_WIDTH);
                before = next;
            }
        }
    }

    private static Vec3 onCircle(int plane, double angle, double radius) {
        double a = Math.cos(angle) * radius;
        double b = Math.sin(angle) * radius;
        return plane == 0 ? new Vec3(a, 0, b) : plane == 1 ? new Vec3(a, b, 0) : new Vec3(0, a, b);
    }

    @Override
    public boolean shouldRenderOffScreen() { return true; }

    @Override
    public int getViewDistance() { return VIEW_DISTANCE; }

    @Override
    public AABB getRenderBoundingBox(E block) {
        BlockOutline outline = block.outline();
        AABB own = new AABB(block.getBlockPos());
        return outline == null ? own : own.minmax(outline.box().move(block.getBlockPos()));
    }
}
