package com.storynpcs.lite.skin;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SkinPackTest {
    private static byte[] picture(int height, Color arm) throws IOException {
        var image = new BufferedImage(64, height, BufferedImage.TYPE_INT_ARGB);
        for (int x = 40; x < 56; x++) for (int y = 16; y < 32; y++) image.setRGB(x, y, arm.getRGB());
        var out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    @Test void sameSkinsGiveTheSamePackSoThatPlayersLoadItOnce() throws IOException {
        var red = Map.of(SkinPack.own("a"), picture(64, Color.RED), SkinPack.own("b"), picture(64, Color.BLUE));
        assertEquals(SkinPack.of(red).sha1(), SkinPack.of(red).sha1());
    }

    @Test void holdsTheSkinsWhereTheGameLooksForThem() throws IOException {
        SkinPack pack = SkinPack.of(Map.of(SkinPack.own("guards/tall"), picture(64, Color.RED)));
        Set<String> names = new HashSet<>();
        try (var zip = new ZipInputStream(new ByteArrayInputStream(pack.zip()))) {
            for (var file = zip.getNextEntry(); file != null; file = zip.getNextEntry()) names.add(file.getName());
        }
        assertEquals(Set.of("pack.mcmeta", "assets/storynpcs/textures/entity/guards/tall.png"), names);
        assertEquals(Set.of(Identifier.fromNamespaceAndPath("storynpcs", "entity/guards/tall")), pack.textures());
    }

    @Test void anOldSkinGetsItsOtherArm() throws IOException {
        BufferedImage whole = ImageIO.read(new ByteArrayInputStream(SkinPack.complete(picture(32, Color.RED))));
        assertEquals(64, whole.getHeight());
        assertEquals(Color.RED.getRGB(), whole.getRGB(38, 54));
    }

    @Test void aNewSkinStaysAsItIs() throws IOException {
        byte[] skin = picture(64, Color.RED);
        assertArrayEquals(skin, SkinPack.complete(skin));
    }

    @Test void refusesWhatIsNoSkin() {
        assertThrows(IOException.class, () -> SkinPack.complete("<html>".getBytes()));
        assertThrows(IOException.class, () -> SkinPack.complete(picture(40, Color.RED)));
    }
}
