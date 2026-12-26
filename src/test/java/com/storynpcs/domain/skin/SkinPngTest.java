package com.storynpcs.domain.skin;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

class SkinPngTest {

    @Test
    void otherProgramsReadExactlyWhatWasPainted() throws IOException {
        int[] pixels = new Random(7).ints(64 * 64).toArray();
        byte[] file = SkinPng.encode(64, pixels);
        BufferedImage read = ImageIO.read(new ByteArrayInputStream(file));
        assertThat(read.getWidth()).isEqualTo(64);
        assertThat(read.getRGB(0, 0, 64, 64, null, 0, 64)).isEqualTo(pixels);
        assertThat(SkinPng.problem(file)).isEmpty();
    }

    @Test
    void theLargestSkinFitsEvenWhenEveryPixelIsDifferent() {
        assertThat(SkinPng.problem(SkinPng.encode(128, new Random(1).ints(128 * 128).toArray()))).isEmpty();
    }

    @Test
    void refusesWhatIsNoSkin() throws IOException {
        assertThat(SkinPng.problem(null)).isPresent();
        assertThat(SkinPng.problem(new byte[500])).hasValueSatisfying(why -> assertThat(why).contains("PNG"));
        assertThat(SkinPng.problem(new byte[SkinPng.MAX_BYTES + 1])).hasValueSatisfying(why ->
                assertThat(why).contains("256 KB"));
        assertThat(SkinPng.problem(picture(4096, 4096))).hasValueSatisfying(why -> assertThat(why).contains("4096x4096"));
        assertThat(SkinPng.problem(picture(64, 32))).isEmpty();
    }

    private static byte[] picture(int width, int height) throws IOException {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_BYTE_BINARY), "png", out);
        return out.toByteArray();
    }
}
