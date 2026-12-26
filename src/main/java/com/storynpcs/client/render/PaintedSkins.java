package com.storynpcs.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.skin.SkinPng;
import com.storynpcs.editor.skin.SkinCanvas;
import com.storynpcs.network.ClientboundSkinPayload;
import com.storynpcs.network.ServerboundSkinRequestPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * The painted skins of the server this client is on. A skin is asked for when
 * it is first drawn, and the server sends it again when it changes. Render
 * thread only.
 */
public final class PaintedSkins {

    private static final Logger LOGGER = LoggerFactory.getLogger(PaintedSkins.class);

    /** A skin as far as it is known: not answered yet, answered with nothing, or a texture. */
    private static final class Known {
        boolean answered;
        ResourceLocation texture;
        boolean slim;
    }

    private static final Map<NamespacedId, Known> KNOWN = new HashMap<>();

    /** The painting that is open in the editor; only the figure in the editor wears it. */
    private static final class Draft {
        NamespacedId npc;
        SkinCanvas canvas;
        ResourceLocation texture;
        /** What the texture shows. */
        int version;
        int size;
    }

    private static final Draft DRAFT = new Draft();

    private PaintedSkins() {}

    /** @return null while the skin is on its way, and when there is none */
    static ResourceLocation texture(NamespacedId id) { return known(id).texture; }

    /** Whether a skin that has arrived was painted for thin arms. */
    static boolean isSlim(NamespacedId id) { return known(id).slim; }

    /** Whether the server has said what this skin looks like, or that it does not have it. */
    public static boolean isAnswered(NamespacedId id) { return known(id).answered; }

    private static Known known(NamespacedId id) {
        Known known = KNOWN.get(id);
        if (known == null) {
            known = new Known();
            KNOWN.put(id, known);
            if (Minecraft.getInstance().getConnection() != null) {
                PacketDistributor.sendToServer(new ServerboundSkinRequestPayload(id.toString()));
            }
        }
        return known;
    }

    public static void receive(ClientboundSkinPayload payload) {
        NamespacedId id = NamespacedId.parse(payload.id()).orElse(null);
        if (id == null) return;
        Known known = KNOWN.computeIfAbsent(id, key -> new Known());
        known.answered = true;
        release(known.texture);
        known.texture = null;
        if (payload.picture().length == 0) return;
        try {
            SkinCanvas picture = read(payload.picture());
            known.slim = picture.slim();
            known.texture = register("painted/" + id.getNamespace() + "/" + id.getPath(), picture);
        } catch (IOException e) {
            LOGGER.warn("Skin {} of this server cannot be shown: {}", id, e.getMessage());
        }
    }

    /** Reads a PNG file from a server or from the player. */
    public static SkinCanvas read(byte[] file) throws IOException {
        var problem = SkinPng.problem(file);
        if (problem.isPresent()) throw new IOException(problem.get());
        try (NativeImage image = NativeImage.read(file)) {
            return canvas(image, false);
        }
    }

    /** @param slim whether the picture is known to be for thin arms, also when it does not look like it */
    static SkinCanvas canvas(NativeImage image, boolean slim) {
        int[] argb = new int[image.getWidth() * image.getHeight()];
        for (int i = 0; i < argb.length; i++) {
            argb[i] = swapped(image.getPixelRGBA(i % image.getWidth(), i / image.getWidth()));
        }
        return slim ? new SkinCanvas(image.getWidth(), image.getHeight(), argb, true)
                : new SkinCanvas(image.getWidth(), image.getHeight(), argb);
    }

    // ---- the open painting ----

    /** Shows a painting on the figure in the editor; null ends that. */
    public static void showDraft(NamespacedId npc, SkinCanvas canvas) {
        if (canvas != DRAFT.canvas) {
            release(DRAFT.texture);
            DRAFT.texture = null;
        }
        DRAFT.npc = npc;
        DRAFT.canvas = canvas;
    }

    static boolean isDraft(NamespacedId id) { return DRAFT.canvas != null && id != null && id.equals(DRAFT.npc); }

    static boolean isDraftSlim() { return DRAFT.canvas.slim(); }

    /** The open painting with everything painted until now. */
    public static ResourceLocation draftTexture() {
        if (DRAFT.texture == null || DRAFT.size != DRAFT.canvas.size()) {
            release(DRAFT.texture);
            DRAFT.texture = register("painting", DRAFT.canvas);
            DRAFT.size = DRAFT.canvas.size();
            DRAFT.version = DRAFT.canvas.version();
        } else if (DRAFT.version != DRAFT.canvas.version()) {
            DRAFT.version = DRAFT.canvas.version();
            var texture = (DynamicTexture) Minecraft.getInstance().getTextureManager().getTexture(DRAFT.texture);
            draw(DRAFT.canvas, texture.getPixels());
            texture.upload();
        }
        return DRAFT.texture;
    }

    // ---- textures ----

    private static ResourceLocation register(String name, SkinCanvas canvas) {
        NativeImage image = new NativeImage(canvas.size(), canvas.size(), false);
        draw(canvas, image);
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, name);
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
        return id;
    }

    private static void draw(SkinCanvas canvas, NativeImage image) {
        for (int y = 0; y < canvas.size(); y++) {
            for (int x = 0; x < canvas.size(); x++) image.setPixelRGBA(x, y, swapped(canvas.pixel(x, y)));
        }
    }

    /** The game keeps red and blue the other way round. */
    private static int swapped(int color) {
        return color & 0xFF00FF00 | (color & 0xFF) << 16 | color >> 16 & 0xFF;
    }

    private static void release(ResourceLocation texture) {
        if (texture != null) Minecraft.getInstance().getTextureManager().release(texture);
    }

    /** Another server has other skins. */
    public static void clear() {
        KNOWN.values().forEach(known -> release(known.texture));
        KNOWN.clear();
        showDraft(null, null);
    }
}
