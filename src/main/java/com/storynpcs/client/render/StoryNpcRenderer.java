package com.storynpcs.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.storynpcs.client.boss.BossShield;
import com.storynpcs.domain.animation.AnimatedPart;
import com.storynpcs.domain.animation.AnimationFrame;
import com.storynpcs.domain.animation.FigurePose;
import com.storynpcs.domain.npc.DisplayProjection;
import com.storynpcs.domain.npc.NpcAi.AnimationStance;
import com.storynpcs.domain.npc.NpcBodyLimb;
import com.storynpcs.domain.npc.NpcCosmeticPart;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDisplay;
import com.storynpcs.domain.npc.NpcEmote;
import com.storynpcs.domain.npc.NpcLimbScale;
import com.storynpcs.domain.npc.NpcVariant;
import com.storynpcs.entity.MobBody;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;

import java.util.Map;
import java.util.Optional;

/**
 * Draws a {@link StoryNpcEntity} (P3-1, issue #58). Human bodies use the player
 * model with authored stance and emote poses. An NPC that looks like a mob is
 * handed to that mob's own renderer by {@link MobBodyRenderer}; this one then
 * only adds the name, title, mark and leash.
 */
public class StoryNpcRenderer extends LivingEntityRenderer<StoryNpcEntity, EntityModel<StoryNpcEntity>> {

    public static final ResourceLocation DEFAULT_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("minecraft", "textures/entity/player/wide/steve.png");

    private final StoryNpcPlayerModel wideModel;
    private final StoryNpcPlayerModel slimModel;
    /** Stands in for the model while a mob's own renderer does the work. */
    private final EntityModel<StoryNpcEntity> noModel = new NoModel();
    private final HumanoidAccessoryLayer accessoryLayer;

    public StoryNpcRenderer(EntityRendererProvider.Context context) {
        super(context, new StoryNpcPlayerModel(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
        this.wideModel = (StoryNpcPlayerModel) this.model;
        this.slimModel = new StoryNpcPlayerModel(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);

        RenderLayerParent<StoryNpcEntity, HumanoidModel<StoryNpcEntity>> humanoidParent =
                new RenderLayerParent<>() {
                    @Override
                    @SuppressWarnings("unchecked")
                    public HumanoidModel<StoryNpcEntity> getModel() {
                        // Only dereferenced while the active model is humanoid —
                        // HumanoidAccessoryLayer guards every call.
                        return (HumanoidModel<StoryNpcEntity>) StoryNpcRenderer.this.getModel();
                    }

                    @Override
                    public ResourceLocation getTextureLocation(StoryNpcEntity entity) {
                        return StoryNpcRenderer.this.getTextureLocation(entity);
                    }
                };
        this.accessoryLayer = new HumanoidAccessoryLayer(this,
                new ItemInHandLayer<>(humanoidParent, context.getItemInHandRenderer()),
                new HumanoidArmorLayer<>(humanoidParent,
                        new HumanoidArmorModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                        new HumanoidArmorModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)),
                        context.getModelManager()));
        // P3-1: cloak/glow overlay passes + MPM cosmetic parts driven by the
        // display projection.
        this.addLayer(new NpcRenderLayer(this));
        this.addLayer(new NpcPartLayer(this));
        this.addLayer(accessoryLayer);
    }

    private EntityModel<StoryNpcEntity> selectModel(StoryNpcEntity entity) {
        DisplayProjection projection = entity.displayProjection();
        NpcVariant variant = projection != null ? projection.variant() : NpcVariant.HUMANOID;
        return variant.modelFamily() == NpcVariant.ModelFamily.HUMANOID_SLIM || NpcSkins.of(projection, entity.isPreview()).slim()
                ? slimModel : wideModel;
    }

    @Override
    public void render(StoryNpcEntity entity, float entityYaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        var viewer = net.minecraft.client.Minecraft.getInstance().player;
        if (viewer != null && entity.isInvisibleTo(viewer)) {
            return; // vanilla still draws the held items and the name of an invisible body
        }
        MobBody mob = entity.mobBody();
        this.model = mob != null ? noModel : selectModel(entity);
        this.shadowRadius = mob != null ? entity.displayProjection().hitbox().width() * 0.6F : 0.5F;
        super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
        if (mob != null) MobBodyRenderer.render(mob, entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
        if (entity.showsShield()) BossShield.render(entity, partialTicks, poseStack, buffer);
    }

    @Override
    protected net.minecraft.client.renderer.RenderType getRenderType(StoryNpcEntity entity, boolean visible,
                                                                     boolean ghostly, boolean glowing) {
        return this.model == noModel ? null : super.getRenderType(entity, visible, ghostly, glowing);
    }

    @Override
    public ResourceLocation getTextureLocation(StoryNpcEntity entity) {
        return NpcSkins.of(entity.displayProjection(), entity.isPreview()).texture();
    }

    /**
     * Humanoid model that consumes the authored resting stance and active
     * emote (P3-1) inside {@code setupAnim}. One model instance draws every NPC
     * of its family, and {@code LivingEntityRenderer} only resets some of its
     * fields, so {@link #setPosture} sets the rest for each NPC, as vanilla's
     * {@code PlayerRenderer.setModelProperties} does for each player.
     */
    static final class StoryNpcPlayerModel extends PlayerModel<StoryNpcEntity> {
        /** From the shoulder joint down to the hand, in blocks. */
        private static final float HAND = 0.625F;
        private final ModelPart[] animated;
        private final FigurePose figure = new FigurePose();

        StoryNpcPlayerModel(net.minecraft.client.model.geom.ModelPart root, boolean slim) {
            super(root, slim);
            // In the order of AnimatedPart.
            this.animated = new ModelPart[] {head, body, rightArm, leftArm, rightLeg, leftLeg};
        }

        @Override
        public void setupAnim(StoryNpcEntity entity, float limbSwing, float limbSwingAmount,
                              float ageInTicks, float netHeadYaw, float headPitch) {
            NpcEmote emote = entity.activeEmote();
            setPosture(entity.animationStance(), emote, entity.isCrouching());
            straighten();
            super.setupAnim(entity, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);
            applyEmote(emote, entity.emoteProgress(), ageInTicks);
            if (entity.figure().isHeld()) straighten(); // an author needs a figure that keeps still
            DisplayProjection look = entity.displayProjection();
            // The animator drags the joints where they usually are.
            applyAnimation(entity.figure().at(limbSwingAmount, ageInTicks),
                    look == null || entity.figure().isHeld() ? Map.of() : look.bodyScale());
        }

        /** Vanilla sets most angles and places of the parts, but not those that only an animation moves. */
        void straighten() {
            for (ModelPart part : animated) part.resetPose();
        }

        private void applyAnimation(AnimationFrame frame, Map<NpcBodyLimb, NpcLimbScale> proportions) {
            for (int i = 0; i < animated.length; i++) {
                AnimatedPart part = AnimatedPart.values()[i];
                figure.position(part).set(animated[i].x, animated[i].y, animated[i].z);
                figure.angles(part).set(animated[i].xRot, animated[i].yRot, animated[i].zRot);
            }
            figure.apply(frame);
            for (int i = 0; i < animated.length; i++) {
                AnimatedPart part = AnimatedPart.values()[i];
                var at = figure.position(part);
                var angles = figure.angles(part);
                animated[i].setPos(at.x, at.y, at.z);
                animated[i].setRotation(angles.x, angles.y, angles.z);
            }
            BodyProportions.apply(this, proportions);
            alignOuterLayer();
        }

        /** Sets every posture field vanilla leaves alone, so none carries over from the NPC drawn before. */
        void setPosture(AnimationStance stance, NpcEmote emote, boolean sneaking) {
            // LivingEntityRenderer has already set riding for this NPC.
            this.riding = this.riding || stance == AnimationStance.SITTING;
            this.crouching = sneaking || stance == AnimationStance.SNEAKING || emote == NpcEmote.CRAWL;
            this.leftArmPose = this.rightArmPose = switch (stance) {
                case DANCING -> ArmPose.THROW_SPEAR;
                case AIMING -> ArmPose.BOW_AND_ARROW;
                default -> ArmPose.EMPTY;
            };
        }

        void applyEmote(NpcEmote emote, float progress, float ageInTicks) {
            NpcEmoteAnimator.apply(this, emote, progress, ageInTicks);
            alignOuterLayer();
        }

        /** Vanilla lined the outer skin layer up before the emote and the proportions moved the limbs. */
        private void alignOuterLayer() {
            this.hat.copyFrom(this.head);
            this.leftPants.copyFrom(this.leftLeg);
            this.rightPants.copyFrom(this.rightLeg);
            this.leftSleeve.copyFrom(this.leftArm);
            this.rightSleeve.copyFrom(this.rightArm);
            this.jacket.copyFrom(this.body);
        }

        /** A held item sits where the hand of a longer or thicker arm is, but keeps its own size. */
        @Override
        public void translateToHand(HumanoidArm side, PoseStack poseStack) {
            ModelPart arm = getArm(side);
            float x = arm.xScale, y = arm.yScale, z = arm.zScale;
            arm.xScale = arm.yScale = arm.zScale = 1;
            super.translateToHand(side, poseStack);
            arm.xScale = x;
            arm.yScale = y;
            arm.zScale = z;
            poseStack.translate(0, HAND * (y - 1), 0);
        }
    }

    /** Draws nothing. */
    private static final class NoModel extends EntityModel<StoryNpcEntity> {
        @Override
        public void setupAnim(StoryNpcEntity entity, float limbSwing, float limbSwingAmount,
                              float ageInTicks, float netHeadYaw, float headPitch) {}

        @Override
        public void renderToBuffer(PoseStack poseStack, com.mojang.blaze3d.vertex.VertexConsumer buffer,
                                   int light, int overlay, int color) {}
    }

    /**
     * Held items and armor render through the vanilla humanoid layers behind a
     * {@link RenderLayerParent} proxy typed to {@link HumanoidModel}. The proxy
     * is only dereferenced after the instance check, so non-humanoid variants
     * simply skip the pass.
     */
    static final class HumanoidAccessoryLayer
            extends RenderLayer<StoryNpcEntity, EntityModel<StoryNpcEntity>> {
        private final ItemInHandLayer<StoryNpcEntity, HumanoidModel<StoryNpcEntity>> itemLayer;
        private final HumanoidArmorLayer<StoryNpcEntity,
                HumanoidModel<StoryNpcEntity>, HumanoidModel<StoryNpcEntity>> armorLayer;

        HumanoidAccessoryLayer(
                RenderLayerParent<StoryNpcEntity, EntityModel<StoryNpcEntity>> parent,
                ItemInHandLayer<StoryNpcEntity, HumanoidModel<StoryNpcEntity>> itemLayer,
                HumanoidArmorLayer<StoryNpcEntity,
                        HumanoidModel<StoryNpcEntity>, HumanoidModel<StoryNpcEntity>> armorLayer) {
            super(parent);
            this.itemLayer = itemLayer;
            this.armorLayer = armorLayer;
        }

        @Override
        public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                           StoryNpcEntity entity, float limbSwing, float limbSwingAmount,
                           float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
            if (!(getParentModel() instanceof HumanoidModel)) return;
            itemLayer.render(poseStack, buffer, packedLight, entity, limbSwing, limbSwingAmount,
                    partialTick, ageInTicks, netHeadYaw, headPitch);
            armorLayer.render(poseStack, buffer, packedLight, entity, limbSwing, limbSwingAmount,
                    partialTick, ageInTicks, netHeadYaw, headPitch);
        }
    }

    public static ResourceLocation resolveTexture(Optional<NpcDefinition> defOpt) {
        if (defOpt.isPresent()) {
            NpcDisplay display = defOpt.get().getDisplay();
            if (display != null) {
                try {
                    return ResourceLocation.parse(com.storynpcs.domain.npc.DisplayProjectionResolver
                            .resolve(display).skinTexture().toString());
                } catch (Exception ignored) {}
            }
        }
        return DEFAULT_TEXTURE;
    }

    /**
     * Model scale from the projection: authored scaleX/Y/Z times the modelSize
     * factor (modelSize 5 = scale 1.0, matching the hitbox projection).
     */
    @Override
    protected void scale(StoryNpcEntity entity, PoseStack poseStack, float partialTick) {
        DisplayProjection projection = entity.displayProjection();
        if (projection == null) return;
        float sizeScale = projection.modelSize() / 5.0f;
        poseStack.scale(projection.scaleX() * sizeScale,
                projection.scaleY() * sizeScale,
                projection.scaleZ() * sizeScale);
        // Sitting down on the spot; on a vehicle the whole NPC is lower already. Down is positive here.
        if (this.model != noModel && entity.animationStance() == AnimationStance.SITTING && !entity.isPassenger()) {
            poseStack.translate(0, projection.sitDown(), 0);
        }
    }

    public static Optional<Component> formatNameTag(Optional<NpcDefinition> defOpt) {
        return formatNameTag(defOpt, false);
    }

    /**
     * The name line: visibility comes from the projection's resolved name mode,
     * and the authored tint colors the text.
     */
    public static Optional<Component> formatNameTag(Optional<NpcDefinition> defOpt, boolean attacking) {
        if (defOpt.isEmpty()) {
            return Optional.empty();
        }
        NpcDisplay display = defOpt.get().getDisplay();
        if (display == null) return Optional.empty();
        DisplayProjection projection;
        try {
            projection = com.storynpcs.domain.npc.DisplayProjectionResolver.resolve(display);
        } catch (Exception e) {
            return Optional.empty();
        }

        if (!projection.nameVisible(attacking)) {
            return Optional.empty();
        }
        String name = projection.name() != null ? projection.name() : "StoryNPC";
        int rgb = projection.tint() & 0xFFFFFF;
        return Optional.of(Component.literal(name).withStyle(s -> rgb == 0xFFFFFF ? s : s.withColor(rgb)));
    }

    /** The level in front of the name, in the color that tells this player how hard the NPC is. */
    private static Component withLevel(Component name, StoryNpcEntity entity) {
        int level = entity.getNpcLevel();
        if (level < 1) return name;
        var mod = com.storynpcs.StoryNpcsAccess.mod(entity);
        int own = mod == null ? 0 : mod.getLevelHud().level();
        int color = own < 1 ? 0xFFFFFF : com.storynpcs.domain.level.LevelGap.of(level, own).color();
        return Component.empty()
                .append(com.storynpcs.entity.LevelText.of(level, entity.getNpcRank()).withColor(color))
                .append(" ").append(name);
    }

    /** The title, shown on its own smaller line below the name. */
    public static Optional<Component> formatTitle(Optional<NpcDefinition> defOpt) {
        return defOpt.map(NpcDefinition::getDisplay).map(NpcDisplay::getTitle)
                .map(String::trim).filter(title -> !title.isEmpty())
                .map(title -> Component.literal(title).withStyle(net.minecraft.ChatFormatting.GOLD));
    }

    /**
     * The mark above the name; it also shows while the name itself is hidden.
     * "?" where this player should go next in a quest, otherwise the first
     * available mark whose quest the player can still accept.
     */
    public static Optional<Component> formatMark(Optional<NpcDefinition> defOpt,
                                                 com.storynpcs.runtime.quest.QuestHudState.Marks player) {
        if (defOpt.map(NpcDefinition::getId).filter(id -> player.turnIns().contains(id.toString())).isPresent()) {
            return Optional.of(Component.literal("?")
                    .withStyle(s -> s.withBold(true).withColor(net.minecraft.ChatFormatting.YELLOW)));
        }
        return defOpt.flatMap(def -> def.getEffectiveMarks().stream()
                .filter(mark -> mark.isAvailable() && !mark.displayGlyph().isEmpty())
                .filter(mark -> mark.getQuest() == null
                        || !player.closedQuests().contains(mark.getQuest().toString())).findFirst())
                .map(mark -> Component.literal(mark.displayGlyph())
                        .withStyle(s -> s.withBold(true).withColor(mark.getColor() & 0xFFFFFF)));
    }

    private static com.storynpcs.runtime.quest.QuestHudState.Marks playerMarks(StoryNpcEntity entity) {
        var mod = com.storynpcs.StoryNpcsAccess.mod(entity);
        return mod == null ? com.storynpcs.runtime.quest.QuestHudState.Marks.NONE : mod.getQuestHud().marks();
    }

    @Override
    protected void renderNameTag(
            StoryNpcEntity entity,
            Component displayName,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            float partialTick
    ) {
        if (entity.isPreview() || NpcSpeechBubbles.coversName(entity)) return;
        // The dialogue screen draws this same entity as its portrait; the world
        // nameplate would be drawn inside (and clipped by) the portrait box.
        if (net.minecraft.client.Minecraft.getInstance().screen
                instanceof com.storynpcs.client.gui.DialogueScreen dialogue
                && dialogue.isDrawingPortrait()) {
            return;
        }
        Optional<NpcDefinition> definition = entity.getRenderDefinition();
        if (definition.isEmpty()) {
            // No render view yet (old server, oversized view): show the vanilla custom name the
            // server sets from the definition rather than nothing.
            if (entity.hasCustomName()) {
                super.renderNameTag(entity, displayName, poseStack, buffer, packedLight, partialTick);
            }
            return;
        }
        Component name = formatNameTag(definition, entity.isAggressive())
                .map(plain -> withLevel(plain, entity)).orElse(null);
        Component title = name == null ? null : formatTitle(definition).orElse(null);
        Component mark = formatMark(definition, playerMarks(entity)).orElse(null);
        var anchor = entity.getAttachments().getNullable(net.minecraft.world.entity.EntityAttachment.NAME_TAG,
                0, entity.getViewYRot(partialTick));
        if (anchor == null || !net.neoforged.neoforge.client.ClientHooks.isNameplateInRenderDistance(
                entity, this.entityRenderDispatcher.distanceToSqr(entity))) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(anchor.x, anchor.y + 0.4, anchor.z);
        poseStack.mulPose(this.entityRenderDispatcher.cameraOrientation());
        // Lines stack upwards: title, name, mark.
        float y = 0.0F;
        if (title != null) y = drawPlateLine(title, y, 0.7F, true, poseStack, buffer, packedLight);
        if (name != null) y = drawPlateLine(name, y, 1.0F, true, poseStack, buffer, packedLight);
        // A speech bubble takes the place of the mark.
        if (mark != null && !NpcSpeechBubbles.isTalking(entity)) drawPlateLine(mark, y, 3.0F, false, poseStack, buffer,
                net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
        poseStack.popPose();
    }

    /** Height above the head, in blocks, where the name and title end. */
    static float plateTop(StoryNpcEntity entity) {
        Optional<NpcDefinition> definition = entity.getRenderDefinition();
        if (formatNameTag(definition, entity.isAggressive()).isEmpty()) return 0.2F;
        return formatTitle(definition).isEmpty() ? 0.7F : 0.875F;
    }

    /** Draws one centred line above {@code y} (in blocks) and returns the height above it. */
    private float drawPlateLine(Component text, float y, float size, boolean background,
                                PoseStack poseStack, MultiBufferSource buffer, int light) {
        float scale = 0.025F * size;
        float height = (this.getFont().lineHeight + 1) * scale;
        poseStack.pushPose();
        poseStack.translate(0.0F, y + height, 0.0F);
        poseStack.scale(scale, -scale, scale);
        float x = -this.getFont().width(text) / 2.0F;
        if (background) {
            // The game draws the box slightly in front of its text, so the text
            // is drawn again one step closer to the viewer.
            int shade = (int) (net.minecraft.client.Minecraft.getInstance().options
                    .getBackgroundOpacity(0.25F) * 255.0F) << 24;
            this.getFont().drawInBatch(text, x, 0.0F, 0x20FFFFFF, false, poseStack.last().pose(), buffer,
                    net.minecraft.client.gui.Font.DisplayMode.NORMAL, shade, light);
            poseStack.translate(0.0F, 0.0F, 0.5F);
        }
        this.getFont().drawInBatch(text, x, 0.0F, -1, false, poseStack.last().pose(), buffer,
                net.minecraft.client.gui.Font.DisplayMode.NORMAL, 0, light);
        poseStack.popPose();
        return y + height;
    }
}
