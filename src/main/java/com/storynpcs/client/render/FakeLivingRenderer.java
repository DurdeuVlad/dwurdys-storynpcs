package com.storynpcs.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.storynpcs.entity.FakeLivingEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Renders a {@link FakeLivingEntity} as its configured display entity type
 * (#148): a cached, client-only puppet instance of the display type is
 * constructed once per type and drawn at the puppet's position/rotation.
 * Entities without a display type render nothing.
 */
public class FakeLivingRenderer extends EntityRenderer<FakeLivingEntity, FakeLivingRenderer.FakeLivingRenderState> {

    /** Carries the look of the puppet that stands in for the entity. */
    public static class FakeLivingRenderState extends EntityRenderState {
        @Nullable EntityRenderState puppet;
    }

    private final Map<EntityType<?>, Entity> puppetCache = new HashMap<>();
    private @Nullable Level cacheLevel;

    public FakeLivingRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public FakeLivingRenderState createRenderState() {
        return new FakeLivingRenderState();
    }

    @Override
    public void extractRenderState(FakeLivingEntity fake, FakeLivingRenderState state, float partialTick) {
        super.extractRenderState(fake, state, partialTick);
        Entity puppet = fake.displayEntityType().map(type -> puppet(type, fake.level())).orElse(null);
        if (puppet == null) {
            state.puppet = null;
            return;
        }
        puppet.setPos(fake.getX(), fake.getY(), fake.getZ());
        puppet.xo = puppet.xOld = fake.xOld;
        puppet.yo = puppet.yOld = fake.yOld;
        puppet.zo = puppet.zOld = fake.zOld;
        puppet.setYRot(fake.getYRot());
        puppet.setXRot(fake.getXRot());
        puppet.yRotO = fake.yRotO;
        puppet.xRotO = fake.xRotO;
        puppet.tickCount = fake.tickCount;
        if (puppet instanceof LivingEntity living) {
            living.yBodyRot = fake.yBodyRot;
            living.yBodyRotO = fake.yBodyRotO;
            living.yHeadRot = fake.getYHeadRot();
            living.yHeadRotO = fake.yHeadRotO;
        }
        state.puppet = this.entityRenderDispatcher.extractEntity(puppet, partialTick);
    }

    private @Nullable Entity puppet(EntityType<?> type, Level level) {
        // Cached puppets hold their level: rebuild after dimension/world
        // changes instead of rendering stale-level entities.
        if (level != cacheLevel) {
            puppetCache.clear();
            cacheLevel = level;
        }
        return puppetCache.computeIfAbsent(type, t -> t.create(level, EntitySpawnReason.COMMAND));
    }

    @Override
    public void submit(FakeLivingRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
                       CameraRenderState camera) {
        if (state.puppet != null) {
            this.entityRenderDispatcher.submit(state.puppet, camera, 0, 0, 0, poseStack, collector);
        }
    }
}
