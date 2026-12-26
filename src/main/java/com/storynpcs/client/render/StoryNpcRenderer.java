package com.storynpcs.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.storynpcs.domain.animation.AnimatedPart;
import com.storynpcs.domain.animation.AnimationFrame;
import com.storynpcs.domain.animation.FigurePose;
import com.storynpcs.domain.npc.DisplayProjection;
import com.storynpcs.domain.npc.NpcAi.AnimationStance;
import com.storynpcs.domain.npc.NpcCosmeticPart;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDisplay;
import com.storynpcs.domain.npc.NpcEmote;
import com.storynpcs.domain.npc.NpcVariant;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.client.model.HierarchicalModel;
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

import java.util.EnumMap;
import java.util.Optional;

/**
 * Per-variant renderer for {@link StoryNpcEntity} (P3-1, issue #58). A single
 * entity type projects nine target-compatible variants, so the model is
 * selected per entity inside {@link #render} from geometry baked out of vanilla
 * layer definitions (clean-room — no target model classes or assets). Humanoid
 * variants use the player model with authored stance/emote poses; generic
 * variants use baked vanilla meshes with no entity-specific animation calls.
 */
public class StoryNpcRenderer extends LivingEntityRenderer<StoryNpcEntity, EntityModel<StoryNpcEntity>> {

    public static final ResourceLocation DEFAULT_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("minecraft", "textures/entity/player/wide/steve.png");

    private final StoryNpcPlayerModel wideModel;
    private final StoryNpcPlayerModel slimModel;
    private final EnumMap<NpcVariant, EntityModel<StoryNpcEntity>> variantModels;
    private final HumanoidAccessoryLayer accessoryLayer;

    public StoryNpcRenderer(EntityRendererProvider.Context context) {
        super(context, new StoryNpcPlayerModel(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
        this.wideModel = (StoryNpcPlayerModel) this.model;
        this.slimModel = new StoryNpcPlayerModel(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        this.variantModels = buildVariantModels(context);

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

    private static EnumMap<NpcVariant, EntityModel<StoryNpcEntity>> buildVariantModels(
            EntityRendererProvider.Context context) {
        EnumMap<NpcVariant, EntityModel<StoryNpcEntity>> models = new EnumMap<>(NpcVariant.class);
        models.put(NpcVariant.GOLEM, new GenericNpcModel(context.bakeLayer(ModelLayers.IRON_GOLEM)));
        models.put(NpcVariant.DRAGON, new GenericNpcModel(context.bakeLayer(ModelLayers.ENDER_DRAGON)));
        models.put(NpcVariant.SLIME, new GenericNpcModel(context.bakeLayer(ModelLayers.SLIME)));
        models.put(NpcVariant.CRYSTAL, new GenericNpcModel(context.bakeLayer(ModelLayers.END_CRYSTAL)));
        models.put(NpcVariant.PONY, new GenericNpcModel(context.bakeLayer(ModelLayers.HORSE)));
        return models;
    }

    private EntityModel<StoryNpcEntity> selectModel(StoryNpcEntity entity) {
        DisplayProjection projection = entity.displayProjection();
        NpcVariant variant = projection != null ? projection.variant() : NpcVariant.HUMANOID;
        return switch (variant.modelFamily()) {
            case HUMANOID_WIDE, HUMANOID_FLYING ->
                    NpcSkins.of(projection, entity.isPreview()).slim() ? slimModel : wideModel;
            case HUMANOID_SLIM -> slimModel;
            case GENERIC -> variantModels.getOrDefault(variant, wideModel);
        };
    }

    @Override
    public void render(StoryNpcEntity entity, float entityYaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        var viewer = net.minecraft.client.Minecraft.getInstance().player;
        if (viewer != null && entity.isInvisibleTo(viewer)) {
            return; // vanilla still draws the held items and the name of an invisible body
        }
        this.model = selectModel(entity);
        this.shadowRadius = this.model == wideModel || this.model == slimModel ? 0.5F : 0.7F;
        super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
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
            applyAnimation(entity.figure().at(limbSwingAmount, ageInTicks));
        }

        /** Vanilla sets most angles and places of the parts, but not those that only an animation moves. */
        private void straighten() {
            for (ModelPart part : animated) part.resetPose();
        }

        private void applyAnimation(AnimationFrame frame) {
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
            this.hat.copyFrom(this.head);
            this.jacket.copyFrom(this.body);
            this.rightSleeve.copyFrom(this.rightArm);
            this.leftSleeve.copyFrom(this.leftArm);
            this.rightPants.copyFrom(this.rightLeg);
            this.leftPants.copyFrom(this.leftLeg);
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
            // Vanilla lined the outer skin layer up before the emote moved the limbs.
            this.leftSleeve.copyFrom(this.leftArm);
            this.rightSleeve.copyFrom(this.rightArm);
            this.jacket.copyFrom(this.body);
        }
    }

    /**
     * Non-humanoid variant model: vanilla mesh geometry baked through the
     * registered layer definitions, animated by the generic limb-swing path.
     * Deliberately calls no variant-specific animation state on the entity —
     * a slime-shape NPC and a dragon-shape NPC animate identically here, which
     * is the honest baseline for the generic family.
     */
    static final class GenericNpcModel extends HierarchicalModel<StoryNpcEntity> {
        private final ModelPart root;

        GenericNpcModel(ModelPart root) {
            this.root = root;
        }

        @Override
        public ModelPart root() {
            return root;
        }

        @Override
        public void setupAnim(StoryNpcEntity entity, float limbSwing, float limbSwingAmount,
                              float ageInTicks, float netHeadYaw, float headPitch) {
            // Generic variants have no authored pose surface yet — the mesh
            // renders statically; animation is a documented follow-up.
        }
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
        Component name = formatNameTag(definition, entity.isAggressive()).orElse(null);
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
