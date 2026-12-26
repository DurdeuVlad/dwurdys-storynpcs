package com.storynpcs.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.storynpcs.block.DoorBlockEntity;
import com.storynpcs.block.ScriptBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.model.data.ModelData;

/** Draws a scripted block or door as the block it looks like. */
final class LookRenderer<E extends ScriptBlockEntity<?>> implements BlockEntityRenderer<E> {

    private static final int VIEW_DISTANCE = 256;

    private final RandomSource random = RandomSource.create();

    LookRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(E block, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockPos pos = block.getBlockPos();
        if (!(block instanceof DoorBlockEntity)) {
            draw(block, block.look(), pos, pose, buffers);
            return;
        }
        BlockState look = block.look();
        for (Property<?> property : block.getBlockState().getProperties()) {
            look = copy(property, block.getBlockState(), look);
        }
        draw(block, look, pos, pose, buffers);
        pose.pushPose();
        pose.translate(0, 1, 0);
        draw(block, look.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), pos.above(), pose,
                buffers);
        pose.popPose();
    }

    private static <T extends Comparable<T>> BlockState copy(Property<T> property, BlockState from, BlockState to) {
        return to.trySetValue(property, from.getValue(property));
    }

    /** With the light, shade and tint of the place, so that nobody can tell it from the real one. */
    private void draw(E block, BlockState look, BlockPos pos, PoseStack pose, MultiBufferSource buffers) {
        var blocks = Minecraft.getInstance().getBlockRenderer();
        if (look.getRenderShape() != RenderShape.MODEL) {
            blocks.renderSingleBlock(look, pose, buffers, LevelRenderer.getLightColor(block.getLevel(), pos),
                    OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
            return;
        }
        var model = blocks.getBlockModel(look);
        random.setSeed(look.getSeed(pos));
        for (RenderType type : model.getRenderTypes(look, random, ModelData.EMPTY)) {
            blocks.renderBatched(look, pos, block.getLevel(), pose, buffers.getBuffer(movingType(type)), false,
                    random, ModelData.EMPTY, type);
        }
    }

    private static RenderType movingType(RenderType type) {
        return net.neoforged.neoforge.client.RenderTypeHelper.getMovingBlockRenderType(type);
    }

    @Override
    public int getViewDistance() { return VIEW_DISTANCE; }

    @Override
    public AABB getRenderBoundingBox(E block) {
        return new AABB(block.getBlockPos()).expandTowards(0, 1, 0);
    }
}
