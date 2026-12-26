package com.storynpcs.domain.npc;

import com.storynpcs.domain.common.NamespacedId;

/**
 * Resolved, immutable render projection of an {@link NpcDisplay}. The renderer and
 * entity consume only these typed parameters; resolution rules (fallback assets,
 * remote-source classification, hitbox math) live in {@link DisplayProjectionResolver}.
 */
public record DisplayProjection(
        NpcDisplay.SkinSource skinSource,
        NamespacedId skinTexture,
        String skinPlayer,
        String skinUrl,
        NamespacedId skinPainted,
        NamespacedId cloakTexture,
        NamespacedId glowTexture,
        String name,
        String title,
        NameVisibility nameVisibility,
        int tint,
        float scaleX,
        float scaleY,
        float scaleZ,
        int modelSize,
        String modelType,
        String modelId,
        boolean overlayGlowing,
        boolean showLayers,
        boolean livingAnimation,
        int visibility,
        int bossBarMode,
        NpcDisplay.BossBarColor bossBarColor,
        NpcVariant variant,
        java.util.Map<NpcBodyPart, NpcCosmeticPart> parts,
        String mobId,
        String mobData,
        NamespacedId mobTexture,
        java.util.Map<NpcBodyLimb, NpcLimbScale> bodyScale,
        ProjectedHitbox hitbox) {

    public enum NameVisibility {
        ALWAYS,
        NEVER,
        WHILE_ATTACKING
    }

    /**
     * Projected entity hitbox. {@code solid} is false for statue mode: the entity
     * still projects dimensions (it occupies space) but is never pushable.
     */
    public record ProjectedHitbox(float width, float height, float eyeHeight, boolean solid) {}

    /** How far a human body sinks when it sits down, in blocks before its scale: down to the bent legs. */
    public float sitDown() {
        NpcLimbScale legs = bodyScale.getOrDefault(NpcBodyLimb.LEGS, NpcLimbScale.NORMAL);
        return 0.75F * legs.height() - 0.125F * legs.depth();
    }

    /** Whether the NPC has the body of a mob instead of a human one. */
    public boolean isMob() { return !mobId.isEmpty(); }

    /** The same look with the hitbox of a body of the given size, before the authored scales. */
    public DisplayProjection withBody(float width, float height, float eyeHeight) {
        float size = modelSize / DisplayProjectionResolver.BASE_MODEL_SIZE;
        return new DisplayProjection(skinSource, skinTexture, skinPlayer, skinUrl, skinPainted, cloakTexture, glowTexture,
                name, title, nameVisibility, tint, scaleX, scaleY, scaleZ, modelSize, modelType, modelId,
                overlayGlowing, showLayers, livingAnimation, visibility, bossBarMode, bossBarColor, variant, parts,
                mobId, mobData, mobTexture, bodyScale, new ProjectedHitbox(width * scaleX * size,
                height * scaleY * size, eyeHeight * scaleY * size, hitbox.solid()));
    }

    public boolean nameVisible(boolean attacking) {
        return switch (nameVisibility) {
            case ALWAYS -> true;
            case NEVER -> false;
            case WHILE_ATTACKING -> attacking;
        };
    }

    public boolean isRemoteSkin() {
        return skinSource == NpcDisplay.SkinSource.URL && skinUrl != null && !skinUrl.isBlank();
    }

    public boolean isPlayerSkin() {
        return skinSource == NpcDisplay.SkinSource.PLAYER && skinPlayer != null && !skinPlayer.isBlank();
    }
}
