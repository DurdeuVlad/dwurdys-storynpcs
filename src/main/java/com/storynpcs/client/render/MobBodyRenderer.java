package com.storynpcs.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.npc.DisplayProjection;
import com.storynpcs.entity.MobBody;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/** Draws an NPC that looks like a mob, with the renderer that the game or a mod has for that mob. */
final class MobBodyRenderer {

    private static final Identifier DRAGON = Identifier.withDefaultNamespace("textures/entity/enderdragon/dragon.png");
    private static final Identifier CRYSTAL = Identifier.withDefaultNamespace("textures/entity/end_crystal/end_crystal.png");

    /** What the mob looks like in one frame, and whom to tell when it cannot be drawn. */
    record Drawn(EntityRenderState state, StoryNpcEntity npc) {}

    private MobBodyRenderer() {}

    /** Returns null when the mob cannot be drawn; the NPC then stays a human. */
    static @Nullable Drawn extract(MobBody body, StoryNpcEntity npc, NpcRenderState look, float partialTick) {
        Entity figure = body.figure();
        try {
            figure.vehicle = npc.getVehicle();
            EntityRenderState state = Minecraft.getInstance().getEntityRenderDispatcher().extractEntity(figure, partialTick);
            // These belong to the NPC, and its own renderer draws them.
            state.nameTag = null;
            state.scoreText = null;
            state.leashStates = null;
            state.lightCoords = look.lightCoords;
            state.outlineColor = look.outlineColor;
            return new Drawn(state, npc);
        } catch (RuntimeException | LinkageError broken) {
            giveUp(npc, look.projection, broken);
            return null;
        } finally {
            figure.vehicle = null;
        }
    }

    static void submit(Drawn mob, NpcRenderState npc, PoseStack poseStack, SubmitNodeCollector collector,
                       CameraRenderState camera) {
        DisplayProjection look = npc.projection;
        // A stack of its own: a renderer that fails halfway must not leave its moves behind.
        PoseStack own = new PoseStack();
        own.last().set(poseStack.last());
        float size = look.modelSize() / 5.0F;
        // Width and depth are those of the body, whichever way it faces.
        own.mulPose(Axis.YP.rotationDegrees(-npc.bodyRot));
        own.scale(look.scaleX() * size, look.scaleY() * size, look.scaleZ() * size);
        own.mulPose(Axis.YP.rotationDegrees(npc.bodyRot));
        EntityRenderState state = mob.state();
        // Known only after the state of the NPC was finished.
        state.lightCoords = npc.lightCoords;
        state.outlineColor = npc.outlineColor;
        try {
            draw(state, look, own, collector, camera);
        } catch (RuntimeException | LinkageError broken) {
            giveUp(mob.npc(), look, broken);
        }
    }

    private static void giveUp(StoryNpcEntity npc, DisplayProjection look, Throwable broken) {
        npc.giveUpMobBody();
        StoryNpcs.LOGGER.warn("NPC '{}' shows as a human, {} cannot be drawn: {}",
                look.name(), look.mobId(), broken.toString());
    }

    private static <S extends EntityRenderState> void draw(S state, DisplayProjection look, PoseStack poseStack,
                                                           SubmitNodeCollector collector, CameraRenderState camera) {
        EntityRenderer<?, ? super S> renderer =
                Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(state);
        var offset = renderer.getRenderOffset(state);
        poseStack.translate(offset.x, offset.y, offset.z);
        renderer.submit(state, poseStack, repainted(renderer, state, look, collector), camera);
    }

    /** Swaps the mob's own texture for the one the author chose; saddles, wool and armor stay as they are. */
    @SuppressWarnings("unchecked")
    private static SubmitNodeCollector repainted(EntityRenderer<?, ?> renderer, EntityRenderState state,
                                                 DisplayProjection look, SubmitNodeCollector collector) {
        if (look.mobTexture() == null) return collector;
        Identifier chosen = MovedTextures.find(Identifier.parse(look.mobTexture().toString()));
        Identifier paint = state instanceof LivingEntityRenderState mob && mob.isBaby
                ? MovedTextures.forYoung(chosen) : chosen;
        if (Minecraft.getInstance().getResourceManager().getResource(paint).isEmpty()) return collector;
        Map<RenderType, RenderType> swaps = new HashMap<>();
        Identifier own;
        if (renderer instanceof LivingEntityRenderer<?, ?, ?> living) {
            own = ((LivingEntityRenderer<?, LivingEntityRenderState, ?>) living)
                    .getTextureLocation((LivingEntityRenderState) state);
            swap(swaps, living.getModel()::renderType, own, paint);
        } else if (state.entityType == EntityType.ENDER_DRAGON) {
            own = DRAGON;
        } else if (state.entityType == EntityType.END_CRYSTAL) {
            own = CRYSTAL;
        } else {
            return collector;
        }
        swap(swaps, RenderTypes::entityCutout, own, paint);
        swap(swaps, RenderTypes::entityCutoutCull, own, paint);
        swap(swaps, RenderTypes::entityCutoutZOffset, own, paint);
        swap(swaps, RenderTypes::entityTranslucent, own, paint);
        swap(swaps, RenderTypes::entityTranslucentCullItemTarget, own, paint);
        swap(swaps, RenderTypes::entitySolid, own, paint);
        return new RepaintingCollector(collector, type -> swaps.getOrDefault(type, type));
    }

    private static void swap(Map<RenderType, RenderType> swaps, Function<Identifier, RenderType> type,
                             Identifier own, Identifier paint) {
        swaps.put(type.apply(own), type.apply(paint));
    }
}
