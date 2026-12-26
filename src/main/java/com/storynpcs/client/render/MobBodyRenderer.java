package com.storynpcs.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.npc.DisplayProjection;
import com.storynpcs.entity.MobBody;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/** Draws an NPC that looks like a mob, with the renderer that the game or a mod has for that mob. */
final class MobBodyRenderer {

    private MobBodyRenderer() {}

    static void render(MobBody body, StoryNpcEntity npc, float yaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffer, int light) {
        DisplayProjection look = npc.displayProjection();
        // A stack of its own: a renderer that fails halfway must not leave its moves behind.
        PoseStack own = new PoseStack();
        own.last().pose().set(poseStack.last().pose());
        own.last().normal().set(poseStack.last().normal());
        float size = look.modelSize() / 5.0F;
        float turn = Mth.rotLerp(partialTick, npc.yBodyRotO, npc.yBodyRot);
        // Width and depth are those of the body, whichever way it faces.
        own.mulPose(Axis.YP.rotationDegrees(-turn));
        own.scale(look.scaleX() * size, look.scaleY() * size, look.scaleZ() * size);
        own.mulPose(Axis.YP.rotationDegrees(turn));
        Entity figure = body.figure();
        try {
            figure.vehicle = npc.getVehicle();
            draw(figure, look, yaw, partialTick, own, buffer, light);
        } catch (RuntimeException | LinkageError broken) {
            npc.giveUpMobBody();
            StoryNpcs.LOGGER.warn("NPC '{}' shows as a human, {} cannot be drawn: {}",
                    look.name(), look.mobId(), broken.toString());
        } finally {
            figure.vehicle = null;
        }
    }

    private static <E extends Entity> void draw(E figure, DisplayProjection look, float yaw, float partialTick,
                                                PoseStack poseStack, MultiBufferSource buffer, int light) {
        EntityRenderer<? super E> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(figure);
        var offset = renderer.getRenderOffset(figure, partialTick);
        poseStack.translate(offset.x, offset.y, offset.z);
        renderer.render(figure, yaw, partialTick, poseStack, repainted(renderer, figure, look, buffer), light);
    }

    /** Swaps the mob's own texture for the one the author chose; saddles, wool and armor stay as they are. */
    private static <E extends Entity> MultiBufferSource repainted(EntityRenderer<? super E> renderer, E figure,
                                                                  DisplayProjection look, MultiBufferSource buffer) {
        if (look.mobTexture() == null) return buffer;
        ResourceLocation paint = ResourceLocation.parse(look.mobTexture().toString());
        if (Minecraft.getInstance().getResourceManager().getResource(paint).isEmpty()) return buffer;
        ResourceLocation own = renderer.getTextureLocation(figure);
        Map<RenderType, RenderType> swaps = new HashMap<>();
        if (renderer instanceof LivingEntityRenderer<?, ?> living) swap(swaps, living.getModel()::renderType, own, paint);
        swap(swaps, RenderType::entityCutoutNoCull, own, paint);
        swap(swaps, RenderType::entityCutout, own, paint);
        swap(swaps, RenderType::entityTranslucent, own, paint);
        swap(swaps, RenderType::entitySolid, own, paint);
        return type -> buffer.getBuffer(swaps.getOrDefault(type, type));
    }

    private static void swap(Map<RenderType, RenderType> swaps, Function<ResourceLocation, RenderType> type,
                             ResourceLocation own, ResourceLocation paint) {
        swaps.put(type.apply(own), type.apply(paint));
    }
}
