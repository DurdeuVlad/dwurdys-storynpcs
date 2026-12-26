package com.storynpcs.lite.skin;

import com.storynpcs.domain.skin.SkinPng;
import com.storynpcs.domain.common.NamespacedId;
import net.minecraft.resources.Identifier;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.imageio.ImageIO;

/**
 * A resource pack with skins and nothing else.
 *
 * @param textures the names a client knows them by, without "textures/" and ".png"
 */
public record SkinPack(byte[] zip, String sha1, Set<Identifier> textures) {
    private static final String NAMESPACE = "storynpcs";
    /** From Minecraft 1.21.9 on, where a mannequin can wear a picture of a resource pack. */
    private static final String ABOUT = """
            {"pack":{"description":"Skins of the NPCs on this server","min_format":69,"max_format":9999}}
            """;

    static SkinPack of(Map<Identifier, byte[]> pictures) {
        Map<String, byte[]> files = new TreeMap<>();
        pictures.forEach((id, picture) -> files.put(
                "assets/" + id.getNamespace() + "/textures/" + id.getPath() + ".png", picture));
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            put(zip, "pack.mcmeta", ABOUT.getBytes(StandardCharsets.UTF_8));
            for (var file : files.entrySet()) put(zip, file.getKey(), file.getValue());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return new SkinPack(bytes.toByteArray(), sha1(bytes.toByteArray()), Collections.unmodifiableSet(Set.copyOf(pictures.keySet())));
    }

    /** Without a date, so that the same skins always give the same file and clients keep what they have. */
    private static void put(ZipOutputStream zip, String name, byte[] content) throws IOException {
        var entry = new ZipEntry(name);
        entry.setTime(0);
        zip.putNextEntry(entry);
        zip.write(content);
        zip.closeEntry();
    }

    static String sha1(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- what a picture is called in it ----

    public static Identifier painted(NamespacedId skin) {
        return Identifier.fromNamespaceAndPath(NAMESPACE, "painted/" + skin.toString().replace(':', '/'));
    }

    public static Identifier fromWeb(String url) {
        return Identifier.fromNamespaceAndPath(NAMESPACE, "web/" + sha1(url.getBytes(StandardCharsets.UTF_8)));
    }

    /** One from the folder "skins", under the same name as those that come with the mod. */
    static Identifier own(String path) {
        return Identifier.tryBuild(NAMESPACE, "entity/" + path);
    }

    /** The picture as a client wants it: the old kind of skin has one arm and one leg for both sides. */
    static byte[] complete(byte[] picture) throws IOException {
        var problem = SkinPng.problem(picture);
        if (problem.isPresent()) throw new IOException(problem.get());
        BufferedImage old = ImageIO.read(new ByteArrayInputStream(picture));
        if (old == null) throw new IOException("it is damaged");
        if (old.getHeight() != 32) return picture;
        var whole = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D to = whole.createGraphics();
        to.drawImage(old, 0, 0, null);
        mirrorLimb(whole, 0, 16, 16, 48);
        mirrorLimb(whole, 40, 16, 32, 48);
        to.dispose();
        var out = new ByteArrayOutputStream();
        ImageIO.write(whole, "png", out);
        return out.toByteArray();
    }

    /** A limb is a box of 4x12x4: each side is turned round, and the two outer sides change places. */
    private static void mirrorLimb(BufferedImage skin, int fromX, int fromY, int toX, int toY) {
        flip(skin, fromX + 4, fromY, toX + 4, toY, 4);
        flip(skin, fromX + 8, fromY, toX + 8, toY, 4);
        int side = fromY + 4;
        flip(skin, fromX, side, toX + 8, toY + 4, 12);
        flip(skin, fromX + 4, side, toX + 4, toY + 4, 12);
        flip(skin, fromX + 8, side, toX, toY + 4, 12);
        flip(skin, fromX + 12, side, toX + 12, toY + 4, 12);
    }

    private static void flip(BufferedImage skin, int fromX, int fromY, int toX, int toY, int height) {
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < 4; x++) skin.setRGB(toX + 3 - x, toY + y, skin.getRGB(fromX + x, fromY + y));
        }
    }
}
