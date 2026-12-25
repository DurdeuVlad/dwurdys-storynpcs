package com.storynpcs.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.storynpcs.domain.npc.DisplayProjection;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDisplay;
import com.storynpcs.domain.npc.NpcVariant;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.neoforged.neoforge.client.ClientHooks;

import java.util.EnumMap;
import java.util.Optional;

/**
 * Per-variant renderer for {@link StoryNpcEntity} (P3-1, issue #58). A single
 * entity type projects nine target-compatible variants, so the model is
 * selected per NPC inside {@link #submit} from geometry baked out of vanilla
 * layer definitions (clean-room: no target model classes or assets). Humanoid
 * variants use the player mesh with authored stance/emote poses; generic
 * variants use baked vanilla meshes with no entity-specific animation calls.
 */
public class StoryNpcRenderer
        extends LivingEntityRenderer<StoryNpcEntity, NpcRenderState, EntityModel<NpcRenderState>> {

    public static final Identifier DEFAULT_TEXTURE =
            Identifier.fromNamespaceAndPath("minecraft", "textures/entity/player/wide/steve.png");

    private final StoryNpcPlayerModel wideModel;
    private final StoryNpcPlayerModel slimModel;
    private final EnumMap<NpcVariant, EntityModel<NpcRenderState>> variantModels;

    public StoryNpcRenderer(EntityRendererProvider.Context context) {
        super(context, new StoryNpcPlayerModel(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
        this.wideModel = (StoryNpcPlayerModel) this.model;
        this.slimModel = new StoryNpcPlayerModel(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        this.variantModels = buildVariantModels(context);
        // P3-1: cloak/glow overlay passes + MPM cosmetic parts driven by the
        // display projection.
        this.addLayer(new NpcRenderLayer(this));
        this.addLayer(new NpcPartLayer(this));
        this.addLayer(new HumanoidAccessoryLayer(this, context));
    }

    private static EnumMap<NpcVariant, EntityModel<NpcRenderState>> buildVariantModels(
            EntityRendererProvider.Context context) {
        EnumMap<NpcVariant, EntityModel<NpcRenderState>> models = new EnumMap<>(NpcVariant.class);
        models.put(NpcVariant.GOLEM, new GenericNpcModel(context.bakeLayer(ModelLayers.IRON_GOLEM)));
        models.put(NpcVariant.DRAGON, new GenericNpcModel(context.bakeLayer(ModelLayers.ENDER_DRAGON)));
        models.put(NpcVariant.SLIME, new GenericNpcModel(context.bakeLayer(ModelLayers.SLIME)));
        models.put(NpcVariant.CRYSTAL, new CrystalNpcModel(context.bakeLayer(ModelLayers.END_CRYSTAL)));
        models.put(NpcVariant.PONY, new GenericNpcModel(context.bakeLayer(ModelLayers.HORSE)));
        return models;
    }

    private EntityModel<NpcRenderState> selectModel(NpcRenderState state) {
        EntityModel<NpcRenderState> humanoid = state.slim ? slimModel : wideModel;
        return switch (state.variant.modelFamily()) {
            case HUMANOID_WIDE, HUMANOID_FLYING, HUMANOID_SLIM -> humanoid;
            case GENERIC -> variantModels.getOrDefault(state.variant, wideModel);
        };
    }

    @Override
    public NpcRenderState createRenderState() {
        return new NpcRenderState();
    }

    @Override
    public void extractRenderState(StoryNpcEntity entity, NpcRenderState state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        HumanoidMobRenderer.extractHumanoidRenderState(entity, state, partialTick, this.itemModelResolver);

        DisplayProjection projection = entity.displayProjection();
        NpcSkins.Skin skin = NpcSkins.of(projection);
        state.projection = projection;
        state.variant = projection != null ? projection.variant() : NpcVariant.HUMANOID;
        state.texture = skin.texture();
        state.slim = skin.slim() || state.variant.modelFamily() == NpcVariant.ModelFamily.HUMANOID_SLIM;
        var viewer = Minecraft.getInstance().player;
        // Vanilla would still draw the held items and the name of an invisible body.
        state.hidden = viewer != null && entity.isInvisibleTo(viewer);
        state.setPosture(entity.animationStance(), entity.activeEmote(), state.isCrouching, state.isPassenger,
                holdsSpear(entity) ? HumanoidModel.ArmPose.SPEAR : HumanoidModel.ArmPose.EMPTY);
        state.emoteProgress = entity.emoteProgress();
        if (isPortrait()) {
            state.lightCoords = LightCoordsUtil.FULL_BRIGHT; // a face in a window does not go dark at night
        }
        extractPlate(entity, state, partialTick);
    }

    /** The dialogue screen draws the NPC of the world as its portrait. */
    private static boolean isPortrait() {
        return Minecraft.getInstance().screen instanceof com.storynpcs.client.gui.DialogueScreen dialogue
                && dialogue.isDrawingPortrait();
    }

    /** The main hand decides, as a spear is levelled with the arm that attacks. */
    private static boolean holdsSpear(StoryNpcEntity entity) {
        HumanoidArm arm = entity.getMainArm();
        return entity.getItemHeldByArm(arm).is(ItemTags.SPEARS);
    }

    @Override
    protected float getShadowRadius(NpcRenderState state) {
        if (state.hidden) return 0.0F;
        boolean humanoid = selectModel(state) instanceof StoryNpcPlayerModel;
        return (humanoid ? 0.5F : 0.7F) * state.scale;
    }

    @Override
    public void submit(NpcRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
                       CameraRenderState camera) {
        if (state.hidden) return;
        this.model = selectModel(state);
        super.submit(state, poseStack, collector, camera);
    }

    @Override
    public Identifier getTextureLocation(NpcRenderState state) {
        return state.texture;
    }

    /**
     * The player mesh, posed by the authored resting stance and active emote
     * (P3-1). The pose lives in {@link NpcRenderState}; the emote is laid over
     * it here, after the vanilla animation. The outer skin layer hangs from the
     * limbs and follows them by itself. Armour uses this class too, so it moves
     * with the body.
     */
    static final class StoryNpcPlayerModel extends HumanoidModel<NpcRenderState> {
        /** Half a pixel: slim arms are one pixel narrower than wide ones. */
        private static final float SLIM_HAND_OFFSET = 0.5F;
        /** How far each arm turns away from the look direction while aiming, in radians. */
        private static final float AIM_FRONT_ARM_TURN = 0.5F;
        private static final float AIM_BACK_ARM_TURN = 0.1F;

        private final boolean slim;

        StoryNpcPlayerModel(ModelPart root, boolean slim) {
            super(root, RenderTypes::entityTranslucent);
            this.slim = slim;
        }

        @Override
        public void setupAnim(NpcRenderState state) {
            super.setupAnim(state);
            poseStanceArms(state);
            NpcEmoteAnimator.apply(this, state.emote, state.emoteProgress, state.ageInTicks);
        }

        /**
         * Raises both arms for the dancing and aiming stance. The vanilla arm
         * poses for this move only the main arm when no item is in use, so the
         * stance is laid over the walk swing here.
         */
        private void poseStanceArms(NpcRenderState state) {
            switch (state.stance) {
                case DANCING -> {
                    rightArm.xRot -= Mth.PI;
                    leftArm.xRot -= Mth.PI;
                }
                case AIMING -> {
                    rightArm.xRot += head.xRot - Mth.HALF_PI;
                    leftArm.xRot += head.xRot - Mth.HALF_PI;
                    rightArm.yRot += head.yRot - AIM_FRONT_ARM_TURN;
                    leftArm.yRot += head.yRot + AIM_BACK_ARM_TURN;
                }
                default -> { }
            }
        }

        @Override
        public void translateToHand(NpcRenderState state, HumanoidArm arm, PoseStack poseStack) {
            if (!slim) {
                super.translateToHand(state, arm, poseStack);
                return;
            }
            this.root().translateAndRotate(poseStack);
            ModelPart part = this.getArm(arm);
            float offset = arm == HumanoidArm.RIGHT ? SLIM_HAND_OFFSET : -SLIM_HAND_OFFSET;
            part.x += offset;
            part.translateAndRotate(poseStack);
            part.x -= offset;
        }
    }

    /**
     * Non-humanoid variant model: vanilla mesh geometry baked through the
     * registered layer definitions and drawn in its resting pose. A slime-shape
     * NPC and a dragon-shape NPC behave identically here, which is the honest
     * baseline for the generic family; animation is a documented follow-up.
     */
    static final class GenericNpcModel extends EntityModel<NpcRenderState> {
        GenericNpcModel(ModelPart root) {
            super(root);
        }
    }

    /** The crystal mesh is laid out for its own renderer, which does not turn it upside down as ours does. */
    static final class CrystalNpcModel extends EntityModel<NpcRenderState> {
        private static final float BASE_Y = 20.0F;
        private static final float GLASS_Y = 9.0F;
        private static final float TURN_PER_TICK = 0.05F;

        private final ModelPart base;
        private final ModelPart glass;

        CrystalNpcModel(ModelPart root) {
            super(root);
            this.base = root.getChild("base");
            this.glass = root.getChild("outer_glass");
        }

        @Override
        public void setupAnim(NpcRenderState state) {
            super.setupAnim(state);
            base.y = BASE_Y;
            glass.y = GLASS_Y;
            glass.yRot = state.ageInTicks * TURN_PER_TICK;
        }
    }

    /** Held items and armor, drawn by the vanilla humanoid layers. Other shapes skip them. */
    static final class HumanoidAccessoryLayer extends RenderLayer<NpcRenderState, EntityModel<NpcRenderState>> {
        private final ItemInHandLayer<NpcRenderState, StoryNpcPlayerModel> items;
        private final HumanoidArmorLayer<NpcRenderState, StoryNpcPlayerModel, StoryNpcPlayerModel> wideArmor;
        private final HumanoidArmorLayer<NpcRenderState, StoryNpcPlayerModel, StoryNpcPlayerModel> slimArmor;

        HumanoidAccessoryLayer(StoryNpcRenderer renderer, EntityRendererProvider.Context context) {
            super(renderer);
            // Only asked while the active model is humanoid: submit() checks first.
            RenderLayerParent<NpcRenderState, StoryNpcPlayerModel> humanoid =
                    () -> (StoryNpcPlayerModel) renderer.getModel();
            this.items = new ItemInHandLayer<>(humanoid);
            this.wideArmor = armor(humanoid, context, ModelLayers.PLAYER_ARMOR, false);
            this.slimArmor = armor(humanoid, context, ModelLayers.PLAYER_SLIM_ARMOR, true);
        }

        private static HumanoidArmorLayer<NpcRenderState, StoryNpcPlayerModel, StoryNpcPlayerModel> armor(
                RenderLayerParent<NpcRenderState, StoryNpcPlayerModel> parent,
                EntityRendererProvider.Context context, ArmorModelSet<ModelLayerLocation> layers, boolean slim) {
            return new HumanoidArmorLayer<>(parent,
                    ArmorModelSet.bake(layers, context.getModelSet(), part -> new StoryNpcPlayerModel(part, slim)),
                    context.getEquipmentRenderer());
        }

        @Override
        public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light,
                           NpcRenderState state, float yRot, float xRot) {
            if (!(getParentModel() instanceof StoryNpcPlayerModel)) return;
            items.submit(poseStack, collector, light, state, yRot, xRot);
            (state.slim ? slimArmor : wideArmor).submit(poseStack, collector, light, state, yRot, xRot);
        }
    }

    public static Identifier resolveTexture(Optional<NpcDefinition> defOpt) {
        if (defOpt.isPresent()) {
            NpcDisplay display = defOpt.get().getDisplay();
            if (display != null) {
                try {
                    return Identifier.parse(com.storynpcs.domain.npc.DisplayProjectionResolver
                            .resolve(display).skinTexture().toString());
                } catch (Exception ignored) {}
            }
        }
        return DEFAULT_TEXTURE;
    }

    /**
     * A lying NPC always points the same way, whatever its yaw. Minecraft 1.21.1
     * drew sleepers without a bed like this, and NPCs placed on beds rely on it.
     */
    @Override
    protected void setupRotations(NpcRenderState state, PoseStack poseStack, float bodyRot, float entityScale) {
        boolean lyingWithoutBed = state.hasPose(Pose.SLEEPING) && state.bedOrientation == null;
        super.setupRotations(state, poseStack, lyingWithoutBed ? 0.0F : bodyRot, entityScale);
    }

    /**
     * Model scale from the projection: authored scaleX/Y/Z times the modelSize
     * factor (modelSize 5 = scale 1.0, matching the hitbox projection).
     */
    @Override
    protected void scale(NpcRenderState state, PoseStack poseStack) {
        DisplayProjection projection = state.projection;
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

    /** Decides which lines stand above the head this frame. */
    private void extractPlate(StoryNpcEntity entity, NpcRenderState state, float partialTick) {
        state.nameLine = state.titleLine = state.markLine = null;
        state.plateAnchor = null;
        boolean wanted = state.nameTag != null;
        Component vanillaName = state.nameTag;
        state.nameTag = null;
        if (!wanted || entity.isPreview() || NpcSpeechBubbles.coversName(entity)) return;
        // The world nameplate would be drawn inside (and clipped by) the portrait box.
        if (isPortrait()) return;
        Optional<NpcDefinition> definition = entity.getRenderDefinition();
        if (definition.isEmpty()) {
            // No render view yet (old server, oversized view): show the vanilla custom name the
            // server sets from the definition rather than nothing.
            if (entity.hasCustomName()) state.nameTag = vanillaName;
            return;
        }
        if (!ClientHooks.isNameplateInRenderDistance(entity, state.distanceToCameraSq)) return;
        state.plateAnchor = entity.getAttachments().getNullable(EntityAttachment.NAME_TAG,
                0, entity.getYRot(partialTick));
        state.nameLine = formatNameTag(definition, entity.isAggressive()).orElse(null);
        state.titleLine = state.nameLine == null ? null : formatTitle(definition).orElse(null);
        // A speech bubble takes the place of the mark.
        state.markLine = NpcSpeechBubbles.isTalking(entity) ? null
                : formatMark(definition, playerMarks(entity)).orElse(null);
    }

    @Override
    protected void submitNameDisplay(NpcRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
                                     CameraRenderState camera) {
        super.submitNameDisplay(state, poseStack, collector, camera);
        if (state.plateAnchor == null) return;
        poseStack.pushPose();
        poseStack.translate(state.plateAnchor.x, state.plateAnchor.y + 0.4, state.plateAnchor.z);
        poseStack.mulPose(camera.orientation);
        // Lines stack upwards: title, name, mark.
        float y = 0.0F;
        if (state.titleLine != null) {
            y = submitPlateLine(state.titleLine, y, 0.7F, true, poseStack, collector, state.lightCoords);
        }
        if (state.nameLine != null) {
            y = submitPlateLine(state.nameLine, y, 1.0F, true, poseStack, collector, state.lightCoords);
        }
        if (state.markLine != null) {
            submitPlateLine(state.markLine, y, 3.0F, false, poseStack, collector, LightCoordsUtil.FULL_BRIGHT);
        }
        poseStack.popPose();
    }

    /** Height above the head, in blocks, where the name and title end. */
    static float plateTop(StoryNpcEntity entity) {
        Optional<NpcDefinition> definition = entity.getRenderDefinition();
        if (formatNameTag(definition, entity.isAggressive()).isEmpty()) return 0.2F;
        return formatTitle(definition).isEmpty() ? 0.7F : 0.875F;
    }

    /** Draws one centred line above {@code y} (in blocks) and returns the height above it. */
    private float submitPlateLine(Component text, float y, float size, boolean background,
                                  PoseStack poseStack, SubmitNodeCollector collector, int light) {
        float scale = NAMETAG_SCALE * size;
        float height = (this.getFont().lineHeight + 1) * scale;
        var line = text.getVisualOrderText();
        poseStack.pushPose();
        poseStack.translate(0.0F, y + height, 0.0F);
        poseStack.scale(scale, -scale, scale);
        float x = -this.getFont().width(text) / 2.0F;
        if (background) {
            // The game draws the box slightly in front of its text, so the text
            // is drawn again one step closer to the viewer.
            int shade = Minecraft.getInstance().options.getBackgroundColor(0.25F);
            collector.submitText(poseStack, x, 0.0F, line, false, Font.DisplayMode.NORMAL,
                    light, 0x20FFFFFF, shade, 0);
            poseStack.translate(0.0F, 0.0F, 0.5F);
        }
        collector.submitText(poseStack, x, 0.0F, line, false, Font.DisplayMode.NORMAL, light, -1, 0, 0);
        poseStack.popPose();
        return y + height;
    }
}
