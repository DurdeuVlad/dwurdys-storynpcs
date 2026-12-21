package com.storynpcs.client.render;

import com.mojang.authlib.GameProfile;
import com.storynpcs.client.StoryNpcsClientConfig;
import com.storynpcs.domain.npc.DisplayProjection;
import com.storynpcs.domain.npc.DisplayProjectionResolver;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.HttpTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.SkullBlockEntity;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Turns the skin an author chose into a texture that exists: a file from a
 * resource pack, a player's current skin, or a picture from the web. Anything
 * missing or still loading shows the default skin, never the pink and black
 * missing texture. Render thread only.
 */
public final class NpcSkins {

    /** A resolved texture and whether it was drawn for slim arms. */
    public record Skin(ResourceLocation texture, boolean slim) {}

    private static final Skin DEFAULT = new Skin(
            ResourceLocation.parse(DisplayProjectionResolver.DEFAULT_SKIN.toString()), false);

    private static final Map<ResourceLocation, Skin> FILES = new HashMap<>();
    private static final Map<String, CompletableFuture<Optional<GameProfile>>> PLAYERS = new HashMap<>();
    private static final Map<String, Skin> DOWNLOADS = new HashMap<>();

    private NpcSkins() {}

    public static Skin of(DisplayProjection projection) {
        if (projection == null) return DEFAULT;
        if (!projection.skinPlayer().isEmpty()) return player(projection.skinPlayer());
        if (!projection.skinUrl().isEmpty()) return download(projection.skinUrl());
        return file(ResourceLocation.parse(projection.skinTexture().toString()));
    }

    /** Forgets what was found, so changed resource packs and skins show up. */
    public static void clear() {
        FILES.clear();
        PLAYERS.clear();
        DOWNLOADS.clear();
    }

    private static Skin file(ResourceLocation texture) {
        return FILES.computeIfAbsent(texture, id ->
                Minecraft.getInstance().getResourceManager().getResource(id).isPresent()
                        ? new Skin(id, false) : DEFAULT);
    }

    private static Skin player(String name) {
        Optional<GameProfile> profile = PLAYERS
                .computeIfAbsent(name.toLowerCase(Locale.ROOT), key -> SkullBlockEntity.fetchGameProfile(name)
                        .exceptionally(offline -> Optional.empty()))
                .getNow(Optional.empty());
        if (profile.isEmpty()) return DEFAULT;
        PlayerSkin skin = Minecraft.getInstance().getSkinManager().getInsecureSkin(profile.get());
        return new Skin(skin.texture(), skin.model() == PlayerSkin.Model.SLIM);
    }

    private static Skin download(String url) {
        if (!StoryNpcsClientConfig.DOWNLOAD_SKINS.get() || !isPublicAddress(url)) return DEFAULT;
        return DOWNLOADS.computeIfAbsent(url, address -> {
            Minecraft mc = Minecraft.getInstance();
            String key = UUID.nameUUIDFromBytes(address.getBytes(StandardCharsets.UTF_8)).toString();
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("storynpcs", "web_skins/" + key);
            Path cached = mc.gameDirectory.toPath().resolve("storynpcs-cache").resolve("skins").resolve(key);
            mc.getTextureManager().register(id,
                    new HttpTexture(cached.toFile(), address, DEFAULT.texture(), true, null));
            return new Skin(id, false);
        });
    }

    /** Servers choose the address, so it must not point into the player's own network. */
    static boolean isPublicAddress(String url) {
        try {
            URI uri = URI.create(url);
            String host = uri.getHost();
            if (host == null || !("https".equalsIgnoreCase(uri.getScheme())
                    || "http".equalsIgnoreCase(uri.getScheme()))) {
                return false;
            }
            host = host.toLowerCase(Locale.ROOT);
            // Names only: a literal address is never needed for a picture.
            return host.contains(".") && !host.startsWith("[") && !host.matches("[0-9a-fx.]+")
                    && !host.endsWith(".local") && !host.endsWith(".internal")
                    && !host.endsWith(".lan") && !host.endsWith(".localhost");
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }
}
