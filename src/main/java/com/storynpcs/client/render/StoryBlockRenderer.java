package com.storynpcs.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.storynpcs.block.BlockOutline;
import com.storynpcs.block.StoryBlockEntity;
import com.storynpcs.block.StoryBlocks;
import com.storynpcs.item.StoryNpcsItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Shows an author what a block has to do with, and the blocks that nobody
 * else sees, as long as the block's item or the NPC wand is in a hand.
 */
public class StoryBlockRenderer<E extends StoryBlockEntity<?>> implements BlockEntityRenderer<E> {

    /** Lines of a ball's circles. */
    private static final int SEGMENTS = 48;
    private static final int VIEW_DISTANCE = 128;
    /** With the wand all blocks show themselves, but only what is this near shows its space too. */
    private static final double OUTLINES_WITH_WAND = 24;

    protected StoryBlockRenderer(BlockEntityRendererProvider.Context context) {}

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

    private static boolean isAuthor(LocalPlayer player) { return player != null && player.hasPermissions(2); }

    private static boolean holds(LocalPlayer player, ItemLike item) {
        return player.isHolding(item.asItem());
    }

    @Override
    public void render(E block, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = block.getBlockState();
        LocalPlayer player = Minecraft.getInstance().player;
        if (!isAuthor(player)) return;
        boolean ownItem = holds(player, state.getBlock());
        if (!ownItem && !holds(player, StoryNpcsItems.NPC_WAND.get())) return;
        if (state.getRenderShape() == RenderShape.INVISIBLE) drawModel(state, pose, buffers, LevelRenderer.getLightColor(
                block.getLevel(), block.getBlockPos()));
        BlockOutline outline = block.outline();
        if (outline == null || !ownItem
                && !block.getBlockPos().closerToCenterThan(player.position(), OUTLINES_WITH_WAND)) {
            return;
        }
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        if (outline.round()) drawBall(outline.box(), pose, lines);
        else LevelRenderer.renderLineBox(pose, lines, outline.box(), 0.22F, 0.74F, 0.97F, 1.0F);
    }

    /** The renderer for single blocks leaves out blocks that are invisible in the world. */
    protected static void drawModel(BlockState state, PoseStack pose, MultiBufferSource buffers, int light) {
        var blocks = Minecraft.getInstance().getBlockRenderer();
        blocks.getModelRenderer().renderModel(pose.last(), buffers.getBuffer(ItemBlockRenderTypes.getRenderType(state, false)),
                state, blocks.getBlockModel(state), 1.0F, 1.0F, 1.0F, light, OverlayTexture.NO_OVERLAY,
                ModelData.EMPTY, null);
    }

    /** Three circles, one for each direction to look from. */
    private static void drawBall(AABB box, PoseStack pose, VertexConsumer lines) {
        Vec3 middle = box.getCenter();
        double radius = box.getXsize() / 2;
        for (int plane = 0; plane < 3; plane++) {
            Vec3 before = onCircle(plane, 0, radius);
            for (int i = 1; i <= SEGMENTS; i++) {
                Vec3 next = onCircle(plane, 2 * Math.PI * i / SEGMENTS, radius);
                Vec3 way = next.subtract(before).normalize();
                for (Vec3 end : new Vec3[] {before, next}) {
                    lines.addVertex(pose.last(), middle.add(end).toVector3f())
                            .setColor(0.22F, 0.74F, 0.97F, 1.0F)
                            .setNormal(pose.last(), (float) way.x, (float) way.y, (float) way.z);
                }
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
    public boolean shouldRenderOffScreen(E block) { return true; }

    @Override
    public int getViewDistance() { return VIEW_DISTANCE; }

    @Override
    public AABB getRenderBoundingBox(E block) {
        BlockOutline outline = block.outline();
        AABB own = new AABB(block.getBlockPos());
        return outline == null ? own : own.minmax(outline.box().move(block.getBlockPos()));
    }
}
