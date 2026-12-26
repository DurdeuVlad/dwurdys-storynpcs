package com.storynpcs.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.storynpcs.block.DoorBlockEntity;
import com.storynpcs.block.ScriptBlockEntity;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Draws a scripted block or door as the block it looks like. */
final class LookRenderer<E extends ScriptBlockEntity<?>> implements BlockEntityRenderer<E, LookRenderer.Shown> {

    private static final int VIEW_DISTANCE = 256;

    /** A block, and for a door the half above it. */
    static final class Shown extends BlockEntityRenderState {
        final Part lower = new Part();
        final Part upper = new Part();
    }

    private static final class Part {
        /** With the light, shade and tint of the place, so that nobody can tell it from the real one. */
        @Nullable MovingBlockRenderState block;
        /** Chests, heads and other blocks that the world does not draw by itself either. */
        final BlockModelRenderState special = new BlockModelRenderState();
        int light;
    }

    private final BlockModelResolver models;

    LookRenderer(BlockEntityRendererProvider.Context context) {
        this.models = context.blockModelResolver();
    }

    @Override
    public Shown createRenderState() { return new Shown(); }

    @Override
    public void extractRenderState(E block, Shown shown, float partialTick, Vec3 camera,
                                   ModelFeatureRenderer.@Nullable CrumblingOverlay breaking) {
        BlockEntityRenderer.super.extractRenderState(block, shown, partialTick, camera, breaking);
        clear(shown.lower);
        clear(shown.upper);
        if (!(block.getLevel() instanceof ClientLevel level)) return;
        BlockPos pos = block.getBlockPos();
        BlockState look = block.look();
        if (!(block instanceof DoorBlockEntity)) {
            extract(shown.lower, look, pos, level);
            return;
        }
        for (Property<?> property : block.getBlockState().getProperties()) {
            look = copy(property, block.getBlockState(), look);
        }
        extract(shown.lower, look, pos, level);
        extract(shown.upper, look.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), pos.above(),
                level);
    }

    private static void clear(Part part) {
        part.block = null;
        part.special.clear();
    }

    private void extract(Part part, BlockState look, BlockPos pos, ClientLevel level) {
        if (look.getRenderShape() != RenderShape.MODEL) {
            models.update(part.special, look, StoryBlockRenderer.DISPLAY);
            part.light = LevelRenderer.getLightCoords(level, pos);
            return;
        }
        MovingBlockRenderState block = new MovingBlockRenderState();
        block.randomSeedPos = pos;
        block.blockPos = pos;
        block.blockState = look;
        block.biome = level.getBiome(pos);
        block.cardinalLighting = level.cardinalLighting();
        block.lightEngine = level.getLightEngine();
        part.block = block;
    }

    private static <T extends Comparable<T>> BlockState copy(Property<T> property, BlockState from, BlockState to) {
        return to.trySetValue(property, from.getValue(property));
    }

    @Override
    public void submit(Shown shown, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        submit(shown.lower, pose, collector);
        pose.pushPose();
        pose.translate(0, 1, 0);
        submit(shown.upper, pose, collector);
        pose.popPose();
    }

    private static void submit(Part part, PoseStack pose, SubmitNodeCollector collector) {
        if (part.block != null) collector.submitMovingBlock(pose, part.block);
        else part.special.submit(pose, collector, part.light, OverlayTexture.NO_OVERLAY, 0);
    }

    @Override
    public int getViewDistance() { return VIEW_DISTANCE; }

    @Override
    public AABB getRenderBoundingBox(E block) {
        return new AABB(block.getBlockPos()).expandTowards(0, 1, 0);
    }
}
