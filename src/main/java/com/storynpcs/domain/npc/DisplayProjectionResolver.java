package com.storynpcs.domain.npc;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;

import java.net.URI;
import java.util.regex.Pattern;

/**
 * Deterministically resolves an {@link NpcDisplay} into a {@link DisplayProjection}.
 * Every invalid asset produces a stable fallback plus a diagnostic — never an
 * exception into the render path and never a different result for identical input.
 */
public final class DisplayProjectionResolver {

    /** Fallback skin when the authored source cannot be resolved deterministically. */
    public static final NamespacedId DEFAULT_SKIN =
            NamespacedId.of("minecraft:textures/entity/player/wide/steve.png");

    /** Vanilla player base hitbox in blocks; modelSize 5 maps to scale 1.0. */
    private static final float BASE_WIDTH = 0.6f;
    private static final float BASE_HEIGHT = 1.8f;
    private static final float EYE_RATIO = 0.9f;
    static final float BASE_MODEL_SIZE = 5.0f;

    private static final Pattern MINECRAFT_USERNAME = Pattern.compile("^[A-Za-z0-9_]{3,16}$");

    private DisplayProjectionResolver() {}

    public static DisplayProjection resolve(NpcDisplay display) {
        return resolve(display, ValidationResult.valid()).projection();
    }

    public static Resolution resolve(NpcDisplay display, ValidationResult diagnostics) {
        if (diagnostics == null) diagnostics = ValidationResult.valid();
        if (display == null) {
            diagnostics.addError("DISPLAY_MISSING",
                    "NPC definition has no display block - rendering with the default projection");
            return new Resolution(defaultProjection(), diagnostics);
        }

        NamespacedId skinTexture;
        String skinPlayer = "";
        String skinUrl = "";
        NamespacedId skinPainted = null;
        switch (display.getSkinSource()) {
            case PLAYER -> {
                skinPlayer = display.getSkinPlayer().trim();
                if (!MINECRAFT_USERNAME.matcher(skinPlayer).matches()) {
                    diagnostics.addError("SKIN_PLAYER_INVALID",
                            "skinPlayer '" + skinPlayer + "' is not a valid Minecraft username "
                                    + "(3-16 letters, digits, underscores) - falling back to the default skin");
                    skinPlayer = "";
                    skinTexture = DEFAULT_SKIN;
                } else {
                    // Live profile resolution is client-runtime; the projection carries
                    // the validated identity plus a deterministic placeholder.
                    skinTexture = DEFAULT_SKIN;
                }
            }
            case URL -> {
                skinUrl = display.getSkinUrl().trim();
                if (!isValidAssetUrl(skinUrl)) {
                    diagnostics.addError("SKIN_URL_INVALID",
                            "skinUrl '" + skinUrl + "' is not a well-formed http(s) URL "
                                    + "- falling back to the default skin");
                    skinUrl = "";
                    skinTexture = DEFAULT_SKIN;
                } else {
                    skinTexture = DEFAULT_SKIN;
                }
            }
            case PAINTED -> {
                // The client asks the server for the picture and shows the default until it is there.
                skinPainted = optionalTextureId(display.getSkinPainted(), "SKIN_PAINTED_INVALID", diagnostics);
                skinTexture = DEFAULT_SKIN;
            }
            default -> skinTexture = resolveTextureId(display.getSkinTexture(), DEFAULT_SKIN,
                    "SKIN_TEXTURE_INVALID", diagnostics);
        }

        NamespacedId cloak = optionalTextureId(display.getCloakTexture(), "CLOAK_TEXTURE_INVALID", diagnostics);
        NamespacedId glow = optionalTextureId(display.getGlowTexture(), "GLOW_TEXTURE_INVALID", diagnostics);

        DisplayProjection.NameVisibility nameVisibility;
        if (!display.isShowName() || display.getShowNameMode() == 1) {
            nameVisibility = DisplayProjection.NameVisibility.NEVER;
        } else if (display.getShowNameMode() == 2) {
            nameVisibility = DisplayProjection.NameVisibility.WHILE_ATTACKING;
        } else {
            nameVisibility = DisplayProjection.NameVisibility.ALWAYS;
        }

        NpcVariant variant = display.getVariant() == null ? NpcVariant.HUMANOID : display.getVariant();

        // Cosmetic parts only render on humanoid-capable variants — they are
        // kept in the projection for non-humanoid variants so reselecting a
        // humanoid variant doesn't lose authored data, but a diagnostic is
        // emitted so the incompatibility is observable rather than silent.
        java.util.Map<NpcBodyPart, NpcCosmeticPart> parts = display.getParts();
        if (!parts.isEmpty() && display.isMob()) {
            diagnostics.addError("PARTS_VARIANT_INCOMPATIBLE",
                    parts.size() + " cosmetic part(s) configured on the body of '" + display.mobId()
                            + "' - parts only render on human bodies");
        }

        float sizeScale = display.getModelSize() / BASE_MODEL_SIZE;
        var bodyScale = display.isMob() ? java.util.Map.<NpcBodyLimb, NpcLimbScale>of() : display.getBodyScale();
        float width = variant.baseWidth() * display.getScaleX() * sizeScale
                * bodyScale.getOrDefault(NpcBodyLimb.BODY, NpcLimbScale.NORMAL).width();
        float height = variant.baseHeight() * display.getScaleY() * sizeScale * heightShare(bodyScale);
        boolean solid = display.getHitboxState() != 1;
        DisplayProjection.ProjectedHitbox hitbox = new DisplayProjection.ProjectedHitbox(
                width, height, height * variant.eyeRatio(), solid);

        return new Resolution(new DisplayProjection(
                display.getSkinSource(), skinTexture, skinPlayer, skinUrl, skinPainted,
                cloak, glow,
                display.getName() == null ? "StoryNPC" : display.getName(),
                display.getTitle() == null ? "" : display.getTitle(),
                nameVisibility, display.getTint(),
                display.getScaleX(), display.getScaleY(), display.getScaleZ(),
                display.getModelSize(),
                display.getModelType() == null ? "humanoid" : display.getModelType(),
                display.getModelId(),
                display.isOverlayGlowing(), display.isShowLayers(), display.hasLivingAnimation(),
                display.getVisibility(), display.getBossBarMode(), display.getBossBarColor(),
                variant, parts,
                display.mobId(), display.getMobData(), mobTexture(display, diagnostics), bodyScale,
                hitbox), diagnostics);
    }

    /** Height of a body with these proportions compared to a normal one: legs and body are 12 pixels, a head 8. */
    static float heightShare(java.util.Map<NpcBodyLimb, NpcLimbScale> bodyScale) {
        if (bodyScale.isEmpty()) return 1.0f;
        return (12 * bodyScale.getOrDefault(NpcBodyLimb.LEGS, NpcLimbScale.NORMAL).height()
                + 12 * bodyScale.getOrDefault(NpcBodyLimb.BODY, NpcLimbScale.NORMAL).height()
                + 8 * bodyScale.getOrDefault(NpcBodyLimb.HEAD, NpcLimbScale.NORMAL).height()) / 32;
    }

    /**
     * The texture an author made for the mob, or null for the mob's own. Before NPCs could look like
     * any mob, the golem and the other mob variants used the skin field for it, where a human skin
     * may stand as well.
     */
    private static NamespacedId mobTexture(NpcDisplay display, ValidationResult diagnostics) {
        if (!display.isMob()) return null;
        String texture = display.getMobTexture();
        String skin = display.getSkinTexture();
        if (texture.isEmpty() && display.getModelId().isEmpty()
                && display.getSkinSource() == NpcDisplay.SkinSource.TEXTURE
                && !skin.startsWith("storynpcs:textures/entity/") && !skin.contains("/player/")) {
            texture = skin;
        }
        return optionalTextureId(texture, "MOB_TEXTURE_INVALID", diagnostics);
    }

    /** Stable content fingerprint used by {@link DisplayProjectionCache} invalidation. */
    public static String fingerprint(NpcDisplay display) {
        if (display == null) return "<null>";
        StringBuilder partsFp = new StringBuilder();
        for (var entry : display.getParts().entrySet()) {
            partsFp.append(entry.getKey().wire()).append(':')
                    .append(entry.getValue().type()).append(':')
                    .append(Integer.toHexString(entry.getValue().color())).append(':')
                    .append(entry.getValue().behavior().wire()).append(';');
        }
        return String.join("", String.valueOf(display.getName()), String.valueOf(display.getTitle()),
                String.valueOf(display.getSkinTexture()),
                String.valueOf(display.getSkinSource()), String.valueOf(display.getSkinUrl()),
                String.valueOf(display.getSkinPlayer()), String.valueOf(display.getSkinPainted()),
                String.valueOf(display.getCloakTexture()), String.valueOf(display.getGlowTexture()),
                String.valueOf(display.isOverlayGlowing()), String.valueOf(display.isShowLayers()),
                String.valueOf(display.getVisibility()), String.valueOf(display.getModelType()),
                String.valueOf(display.getModelId()),
                String.valueOf(display.getModelSize()),
                Float.toString(display.getScaleX()), Float.toString(display.getScaleY()),
                Float.toString(display.getScaleZ()),
                String.valueOf(display.isShowName()), String.valueOf(display.getShowNameMode()),
                String.valueOf(display.getTint()), String.valueOf(display.hasLivingAnimation()),
                String.valueOf(display.getHitboxState()), String.valueOf(display.getBossBarMode()),
                String.valueOf(display.getBossBarColor()),
                String.valueOf(display.getVariant()), partsFp.toString(),
                display.getMobData(), display.getMobTexture(), display.getBodyScale().toString());
    }

    private static NamespacedId resolveTextureId(String raw, NamespacedId fallback,
                                                 String code, ValidationResult diagnostics) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            diagnostics.addError("SKIN_TEXTURE_EMPTY",
                    "skinTexture is blank - falling back to the default skin");
            return fallback;
        }
        try {
            return NamespacedId.of(value);
        } catch (IllegalArgumentException invalid) {
            diagnostics.addError(code,
                    "'" + value + "' is not a valid namespaced asset id - falling back to the default");
            return fallback;
        }
    }

    private static NamespacedId optionalTextureId(String raw, String code, ValidationResult diagnostics) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) return null;
        try {
            return NamespacedId.of(value);
        } catch (IllegalArgumentException invalid) {
            diagnostics.addError(code,
                    "'" + value + "' is not a valid namespaced asset id - the layer is disabled");
            return null;
        }
    }

    private static boolean isValidAssetUrl(String url) {
        if (url == null || url.isBlank() || url.length() > 512 || url.chars().anyMatch(Character::isWhitespace)) {
            return false;
        }
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
        String scheme = uri.getScheme();
        return uri.getHost() != null
                && ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme));
    }

    private static DisplayProjection defaultProjection() {
        return new DisplayProjection(
                NpcDisplay.SkinSource.TEXTURE, DEFAULT_SKIN, "", "", null,
                null, null, "StoryNPC", "", DisplayProjection.NameVisibility.ALWAYS,
                0xFFFFFF, 1.0f, 1.0f, 1.0f, 5, "humanoid", "",
                true, true, true, 0, 0, NpcDisplay.BossBarColor.PINK,
                NpcVariant.HUMANOID, java.util.Map.of(), "", "", null, java.util.Map.of(),
                new DisplayProjection.ProjectedHitbox(
                        BASE_WIDTH, BASE_HEIGHT, BASE_HEIGHT * EYE_RATIO, true));
    }

    /** Resolution result carrying the projection plus collected diagnostics. */
    public record Resolution(DisplayProjection projection, ValidationResult diagnostics) {}
}
