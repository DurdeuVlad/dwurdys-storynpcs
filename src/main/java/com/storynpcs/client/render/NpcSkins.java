package com.storynpcs.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.storynpcs.StoryNpcs;
import com.storynpcs.client.StoryNpcsClientConfig;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.DisplayProjection;
import com.storynpcs.domain.npc.DisplayProjectionResolver;
import com.storynpcs.domain.skin.SkinPng;
import com.storynpcs.editor.skin.SkinCanvas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.SkinTextureDownloader;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.component.ResolvableProfile;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Turns the skin an author chose into a texture that exists: a file from a
 * resource pack, a player's current skin, a picture from the web, or a skin
 * painted on this server. Anything missing or still loading
 * shows the default skin, never the pink and black missing texture. Render
 * thread only.
 */
public final class NpcSkins {

    /** A resolved texture and whether it was drawn for slim arms. */
    public record Skin(Identifier texture, boolean slim) {}

    private static final Skin DEFAULT = new Skin(
            Identifier.parse(DisplayProjectionResolver.DEFAULT_SKIN.toString()), false);

    private static final Map<Identifier, Skin> FILES = new HashMap<>();
    private static final Map<String, CompletableFuture<Skin>> PLAYERS = new HashMap<>();
    private static final Map<String, CompletableFuture<Skin>> DOWNLOADS = new HashMap<>();

    private NpcSkins() {}

    public static Skin of(DisplayProjection projection) { return of(projection, false); }

    /** @param editing for the figure in the editor, which also wears what is not saved yet */
    public static Skin of(DisplayProjection projection, boolean editing) {
        if (projection == null) return DEFAULT;
        if (projection.skinPainted() != null) {
            return editing && PaintedSkins.isDraft(projection.skinPainted())
                    ? new Skin(PaintedSkins.draftTexture(), PaintedSkins.isDraftSlim()) : painted(projection.skinPainted());
        }
        if (!projection.skinPlayer().isEmpty()) return player(projection.skinPlayer());
        if (!projection.skinUrl().isEmpty()) return download(projection.skinUrl());
        return file(Identifier.parse(projection.skinTexture().toString()));
    }

    /** Forgets what was found, so changed resource packs and skins show up. */
    public static void clear() {
        FILES.clear();
        PLAYERS.clear();
        DOWNLOADS.clear();
    }

    public static Skin painted(NamespacedId id) {
        Identifier texture = PaintedSkins.texture(id);
        return texture == null ? DEFAULT : new Skin(texture, PaintedSkins.isSlim(id));
    }

    /** The pixels of a skin, whatever it came from, to go on painting from there. */
    public static SkinCanvas canvas(Skin skin) {
        try (NativeImage read = readFile(skin.texture())) {
            NativeImage image = read != null ? read : inMemory(skin.texture());
            if (image != null) {
                int width = image.getWidth();
                int height = image.getHeight();
                if (SkinPng.isSkinSize(width, height)) return PaintedSkins.canvas(image, skin.slim());
                if (width == height && width > SkinPng.MAX_SIZE && width % SkinPng.MAX_SIZE == 0) {
                    try (NativeImage small = smaller(image)) {
                        return PaintedSkins.canvas(small, skin.slim());
                    }
                }
            }
        }
        // Not a skin at all, such as the texture of a machine.
        return skin.equals(DEFAULT) ? PaintedSkins.empty() : canvas(DEFAULT);
    }

    /** A picture of the game or of a resource pack; null when there is none under that name. */
    private static @Nullable NativeImage readFile(Identifier texture) {
        var file = Minecraft.getInstance().getResourceManager().getResource(texture);
        if (file.isEmpty()) return null;
        try (InputStream in = file.get().open()) {
            return NativeImage.read(in);
        } catch (IOException unreadable) {
            StoryNpcs.LOGGER.warn("The picture {} cannot be read: {}", texture, unreadable.toString());
            return null;
        }
    }

    /** Skins from the web, of players and of this server are kept with their pixels. */
    private static @Nullable NativeImage inMemory(Identifier texture) {
        return Minecraft.getInstance().getTextureManager().getTexture(texture) instanceof DynamicTexture picture
                ? picture.getPixels() : null;
    }

    /** Every nth pixel of a picture that is more detailed than the editor can handle. */
    private static NativeImage smaller(NativeImage image) {
        int step = image.getWidth() / SkinPng.MAX_SIZE;
        NativeImage small = new NativeImage(SkinPng.MAX_SIZE, SkinPng.MAX_SIZE, false);
        for (int y = 0; y < SkinPng.MAX_SIZE; y++) {
            for (int x = 0; x < SkinPng.MAX_SIZE; x++) small.setPixel(x, y, image.getPixel(x * step, y * step));
        }
        return small;
    }

    public static Skin file(Identifier texture) {
        return FILES.computeIfAbsent(texture, name -> {
            Identifier id = MovedTextures.find(name);
            return Minecraft.getInstance().getResourceManager().getResource(id).isPresent()
                    ? new Skin(id, id.getPath().contains("/player/slim/")) : DEFAULT;
        });
    }

    private static Skin player(String name) {
        return PLAYERS.computeIfAbsent(name.toLowerCase(Locale.ROOT), key ->
                        Minecraft.getInstance().playerSkinRenderCache()
                                .lookup(ResolvableProfile.createUnresolved(name))
                                .thenApply(found -> found.map(info -> of(info.playerSkin())).orElse(DEFAULT))
                                .exceptionally(offline -> DEFAULT))
                .getNow(DEFAULT);
    }

    private static Skin of(PlayerSkin skin) {
        return new Skin(skin.body().texturePath(), skin.model() == PlayerModelType.SLIM);
    }

    private static Skin download(String url) {
        if (!StoryNpcsClientConfig.DOWNLOAD_SKINS.get() || !isPublicAddress(url)) return DEFAULT;
        return DOWNLOADS.computeIfAbsent(url, address -> {
            Minecraft mc = Minecraft.getInstance();
            String key = UUID.nameUUIDFromBytes(address.getBytes(StandardCharsets.UTF_8)).toString();
            Identifier id = Identifier.fromNamespaceAndPath("storynpcs", "web_skins/" + key);
            Path cached = mc.gameDirectory.toPath().resolve("storynpcs-cache").resolve("skins").resolve(key);
            return new SkinTextureDownloader(mc.getProxy(), mc.getTextureManager(), mc)
                    .downloadAndRegisterSkin(id, cached, address, true)
                    .thenApply(texture -> new Skin(texture.texturePath(), false))
                    .exceptionally(failure -> {
                        StoryNpcs.LOGGER.warn("Could not load the NPC skin {}: {}", address, failure.toString());
                        return DEFAULT;
                    });
        }).getNow(DEFAULT);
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
