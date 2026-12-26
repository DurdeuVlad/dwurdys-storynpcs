package com.storynpcs.domain.npc;

import com.fasterxml.jackson.annotation.JsonProperty;

public class NpcDisplay {
    public enum SkinSource {
        TEXTURE,
        PLAYER,
        URL,
        /** A skin of this world, painted in the game or put into its skins folder. */
        PAINTED
    }

    public enum BossBarColor {
        PINK,
        BLUE,
        RED,
        GREEN,
        YELLOW,
        PURPLE,
        WHITE
    }

    @JsonProperty
    private String name = "StoryNPC";

    @JsonProperty
    private String title = "";

    @JsonProperty
    private String skinTexture = "storynpcs:textures/entity/default.png";

    /** Selects the authored texture, player profile, or remote URL source. */
    @JsonProperty
    private SkinSource skinSource = SkinSource.TEXTURE;

    @JsonProperty
    private String skinUrl = "";

    @JsonProperty
    private String skinPlayer = "";

    /** Which skin of {@code definitions/skins} to wear, as {@code namespace:path}. */
    @JsonProperty
    private String skinPainted = "";

    @JsonProperty
    private String cloakTexture = "";

    @JsonProperty
    private String glowTexture = "";

    @JsonProperty
    private boolean overlayGlowing = true;

    @JsonProperty
    private boolean showLayers = true;

    /** 0 = visible, 1 = hidden, 2 = visibility controlled by availability. */
    @JsonProperty
    private int visibility = 0;

    @JsonProperty
    private String modelType = "humanoid";

    /** Target-compatible entity model variant (classic player, alex, golem, ...). */
    @JsonProperty
    private NpcVariant variant = NpcVariant.HUMANOID;

    /** Entity type whose body the NPC has, such as {@code minecraft:fox}; blank means a human body. */
    @JsonProperty
    private String modelId = "";

    /** Entity data of that mob as text, for example its color: {@code {Color:14b}}. */
    @JsonProperty
    private String mobData = "";

    /** Texture file for that mob; blank means the mob's own. */
    @JsonProperty
    private String mobTexture = "";

    /** Sizes of the parts of a human body; a part that is not listed has its normal size. */
    @JsonProperty
    private java.util.Map<NpcBodyLimb, NpcLimbScale> bodyScale = new java.util.EnumMap<>(NpcBodyLimb.class);

    /** MPM-style cosmetic part attachments keyed by body part. */
    @JsonProperty
    private java.util.Map<NpcBodyPart, NpcCosmeticPart> parts = new java.util.EnumMap<>(NpcBodyPart.class);

    /** What the NPC plays by itself, and when; an animation of this world or one that comes with the mod. */
    @JsonProperty
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY)
    private java.util.Map<com.storynpcs.domain.animation.AnimationMoment, com.storynpcs.domain.common.NamespacedId>
            animations = new java.util.EnumMap<>(com.storynpcs.domain.animation.AnimationMoment.class);

    /** Target-compatible base model size, bounded to 1..30. */
    @JsonProperty
    private int modelSize = 5;

    @JsonProperty
    private float scaleX = 1.0f;

    @JsonProperty
    private float scaleY = 1.0f;

    @JsonProperty
    private float scaleZ = 1.0f;

    @JsonProperty
    private boolean showName = true;

    /** 0 = always, 1 = never, 2 = while attacking. */
    @JsonProperty
    private int showNameMode = 0;

    @JsonProperty
    private int tint = 0xFFFFFF;

    @JsonProperty
    private boolean livingAnimation = true;

    /** 0 = normal hitbox, 1 = statue/no-hitbox, 2 = custom projection mode. */
    @JsonProperty
    private int hitboxState = 0;

    /** 0 = hidden, 1 = visible, 2 = visible while attacking. */
    @JsonProperty
    private int bossBarMode = 0;

    @JsonProperty
    private BossBarColor bossBarColor = BossBarColor.PINK;

    /** True keeps an NPC with a boss bar out of the list of bosses in the journal. */
    @JsonProperty
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_DEFAULT)
    private boolean secretBoss = false;

    public NpcDisplay() {}

    public String getName() { return name; }
    public void setName(String name) { this.name = name == null ? "StoryNPC" : name; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title == null ? "" : title; }

    public String getSkinTexture() { return skinTexture; }
    public void setSkinTexture(String skinTexture) {
        this.skinTexture = boundedText(skinTexture, "skinTexture", 512);
    }

    public SkinSource getSkinSource() { return skinSource; }
    public void setSkinSource(SkinSource skinSource) {
        this.skinSource = skinSource != null ? skinSource : SkinSource.TEXTURE;
    }

    public String getSkinUrl() { return skinUrl; }
    public void setSkinUrl(String skinUrl) {
        this.skinUrl = boundedText(skinUrl, "skinUrl", 512);
        if (!this.skinUrl.isBlank()) this.skinSource = SkinSource.URL;
    }

    public String getSkinPlayer() { return skinPlayer; }
    public void setSkinPlayer(String skinPlayer) {
        this.skinPlayer = boundedText(skinPlayer, "skinPlayer", 64);
        if (!this.skinPlayer.isBlank()) this.skinSource = SkinSource.PLAYER;
    }

    public String getSkinPainted() { return skinPainted; }
    public void setSkinPainted(String skinPainted) {
        this.skinPainted = boundedText(skinPainted, "skinPainted", 256);
        if (!this.skinPainted.isBlank()) this.skinSource = SkinSource.PAINTED;
    }

    /** Whether the NPC wears this painted skin right now. */
    public boolean wearsPainted(com.storynpcs.domain.common.NamespacedId skin) {
        return skinSource == SkinSource.PAINTED && skin != null && skin.toString().equals(skinPainted);
    }

    public String getCloakTexture() { return cloakTexture; }
    public void setCloakTexture(String cloakTexture) {
        this.cloakTexture = boundedText(cloakTexture, "cloakTexture", 512);
    }

    public String getGlowTexture() { return glowTexture; }
    public void setGlowTexture(String glowTexture) {
        this.glowTexture = boundedText(glowTexture, "glowTexture", 512);
    }

    public boolean isOverlayGlowing() { return overlayGlowing; }
    public void setOverlayGlowing(boolean overlayGlowing) { this.overlayGlowing = overlayGlowing; }

    public boolean isShowLayers() { return showLayers; }
    public void setShowLayers(boolean showLayers) { this.showLayers = showLayers; }

    public int getVisibility() { return visibility; }
    public void setVisibility(int visibility) { this.visibility = boundedInt(visibility, 0, 2, "visibility"); }

    public String getModelType() { return modelType; }
    public void setModelType(String modelType) { this.modelType = modelType == null ? "humanoid" : modelType; }

    public NpcVariant getVariant() { return variant; }
    public void setVariant(NpcVariant variant) {
        this.variant = variant == null ? NpcVariant.HUMANOID : variant;
    }

    /** Live map of authored cosmetic parts; empty when no part is configured. */
    public java.util.Map<NpcBodyPart, NpcCosmeticPart> getParts() {
        return java.util.Collections.unmodifiableMap(parts);
    }

    public void setParts(java.util.Map<NpcBodyPart, NpcCosmeticPart> parts) {
        java.util.EnumMap<NpcBodyPart, NpcCosmeticPart> copy = new java.util.EnumMap<>(NpcBodyPart.class);
        if (parts != null) {
            for (var entry : parts.entrySet()) {
                NpcBodyPart part = entry.getKey();
                NpcCosmeticPart spec = entry.getValue();
                if (part == null || spec == null) continue;
                if (spec.part() != part) {
                    throw new IllegalArgumentException("part key " + part.wire()
                            + " does not match spec part " + spec.part().wire());
                }
                copy.put(part, spec);
            }
        }
        this.parts = copy;
    }

    /** Convenience for single-part authoring; {@code null} spec removes the part. */
    public void setPart(NpcCosmeticPart spec) {
        if (spec == null) return;
        parts.put(spec.part(), spec);
    }

    public void clearPart(NpcBodyPart part) {
        if (part != null) parts.remove(part);
    }

    public java.util.Map<com.storynpcs.domain.animation.AnimationMoment, com.storynpcs.domain.common.NamespacedId>
            getAnimations() {
        return java.util.Collections.unmodifiableMap(animations);
    }

    public void setAnimations(java.util.Map<com.storynpcs.domain.animation.AnimationMoment,
            com.storynpcs.domain.common.NamespacedId> animations) {
        this.animations.clear();
        if (animations != null) animations.forEach(this::setAnimation);
    }

    /** {@code null} takes the animation away. */
    public void setAnimation(com.storynpcs.domain.animation.AnimationMoment moment,
                             com.storynpcs.domain.common.NamespacedId animation) {
        if (moment == null) return;
        if (animation == null) animations.remove(moment);
        else animations.put(moment, animation);
    }

    public String getModelId() { return modelId; }
    public void setModelId(String modelId) { this.modelId = boundedText(modelId, "modelId", 256); }

    /**
     * The entity type this NPC looks like, with its namespace, or "" for a human. The mob variants
     * of earlier versions (golem, dragon, slime, crystal, pony) count as the mob they are drawn after.
     */
    public String mobId() {
        if (modelId.isEmpty()) return variant.mobId();
        return modelId.contains(":") ? modelId : "minecraft:" + modelId;
    }

    /** Whether the NPC has the body of a mob, which its human skin and body settings do not apply to. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean isMob() { return !mobId().isEmpty(); }

    /** Gives the NPC the body of a mob, or with "" a human one. Data and texture belong to the mob before. */
    public void becomeMob(String entityType) {
        String before = mobId();
        setModelId(entityType);
        if (!variant.isHumanoid()) variant = NpcVariant.HUMANOID;
        if (!before.equals(mobId())) mobData = mobTexture = "";
    }

    public String getMobData() { return mobData; }
    public void setMobData(String mobData) { this.mobData = boundedText(mobData, "mobData", 2048); }

    public String getMobTexture() { return mobTexture; }
    public void setMobTexture(String mobTexture) { this.mobTexture = boundedText(mobTexture, "mobTexture", 512); }

    public java.util.Map<NpcBodyLimb, NpcLimbScale> getBodyScale() {
        return java.util.Collections.unmodifiableMap(bodyScale);
    }

    public void setBodyScale(java.util.Map<NpcBodyLimb, NpcLimbScale> bodyScale) {
        java.util.EnumMap<NpcBodyLimb, NpcLimbScale> copy = new java.util.EnumMap<>(NpcBodyLimb.class);
        if (bodyScale != null) {
            bodyScale.forEach((limb, scale) -> {
                if (limb != null && scale != null && !scale.equals(NpcLimbScale.NORMAL)) copy.put(limb, scale);
            });
        }
        this.bodyScale = copy;
    }

    public int getModelSize() { return modelSize; }
    public void setModelSize(int modelSize) { this.modelSize = boundedInt(modelSize, 1, 30, "modelSize"); }

    public float getScaleX() { return scaleX; }
    public void setScaleX(float scaleX) { this.scaleX = boundedScale(scaleX, "scaleX"); }

    public float getScaleY() { return scaleY; }
    public void setScaleY(float scaleY) { this.scaleY = boundedScale(scaleY, "scaleY"); }

    public float getScaleZ() { return scaleZ; }
    public void setScaleZ(float scaleZ) { this.scaleZ = boundedScale(scaleZ, "scaleZ"); }

    public boolean isShowName() { return showName; }
    public void setShowName(boolean showName) { this.showName = showName; }

    /** Resolves legacy visibility and the target-compatible name mode together. */
    public boolean isNameVisible(boolean attacking) {
        if (!showName || showNameMode == 1) return false;
        return showNameMode == 0 || attacking;
    }

    public int getShowNameMode() { return showNameMode; }
    public void setShowNameMode(int showNameMode) {
        this.showNameMode = boundedInt(showNameMode, 0, 2, "showNameMode");
    }

    public int getTint() { return tint; }
    public void setTint(int tint) { this.tint = boundedInt(tint, 0, 0xFFFFFF, "tint"); }

    public boolean hasLivingAnimation() { return livingAnimation; }
    public void setLivingAnimation(boolean livingAnimation) { this.livingAnimation = livingAnimation; }

    public int getHitboxState() { return hitboxState; }
    public void setHitboxState(int hitboxState) {
        this.hitboxState = boundedInt(hitboxState, 0, 2, "hitboxState");
    }

    public int getBossBarMode() { return bossBarMode; }
    public void setBossBarMode(int bossBarMode) {
        this.bossBarMode = boundedInt(bossBarMode, 0, 2, "bossBarMode");
    }

    public boolean isSecretBoss() { return secretBoss; }
    public void setSecretBoss(boolean secretBoss) { this.secretBoss = secretBoss; }

    public BossBarColor getBossBarColor() { return bossBarColor; }
    public void setBossBarColor(BossBarColor bossBarColor) {
        this.bossBarColor = bossBarColor != null ? bossBarColor : BossBarColor.PINK;
    }

    private static String boundedText(String value, String field, int maxLength) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.length() > maxLength) {
            throw new IllegalArgumentException(field + " exceeds " + maxLength + " characters");
        }
        return normalized;
    }

    private static int boundedInt(int value, int min, int max, String field) {
        if (value < min || value > max) {
            throw new IllegalArgumentException(field + " must be between " + min + " and " + max);
        }
        return value;
    }

    private static float boundedScale(float value, String field) {
        if (!Float.isFinite(value) || value < 0.1f || value > 8.0f) {
            throw new IllegalArgumentException(field + " must be finite and between 0.1 and 8.0");
        }
        return value;
    }
}
