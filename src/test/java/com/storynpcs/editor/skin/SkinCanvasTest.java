package com.storynpcs.editor.skin;

import com.storynpcs.editor.skin.SkinCanvas.Stroke;
import com.storynpcs.editor.skin.SkinCanvas.Tool;
import com.storynpcs.editor.skin.SkinFace.Side;
import com.storynpcs.editor.skin.SkinShape.Spot;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class SkinCanvasTest {

    private final SkinShape shape = SkinShape.of(false);

    /** A gray body and no clothes. */
    static SkinCanvas blank() {
        int[] pixels = new int[64 * 64];
        for (SkinFace face : SkinShape.of(false).faces()) {
            if (face.clothes()) continue;
            for (int y = face.v(); y < face.v() + face.rows(); y++) {
                Arrays.fill(pixels, y * 64 + face.u(), y * 64 + face.u() + face.columns(), 0xFF808080);
            }
        }
        return new SkinCanvas(64, 64, pixels);
    }

    static Stroke stroke(Tool tool, int color) { return new Stroke(tool, color, 1, false, false, false); }

    private Spot spot(SkinPart part, boolean clothes, Side side, int column, int row) {
        return new Spot(shape.face(part, clothes, side), column, row);
    }

    @Test
    void paintsOnePixelAndTakesItBack() {
        SkinCanvas canvas = blank();
        canvas.beginStroke();
        canvas.apply(spot(SkinPart.HEAD, false, Side.FRONT, 2, 3), stroke(Tool.BRUSH, 0x112233), shape);
        assertThat(canvas.endStroke()).isTrue();
        assertThat(canvas.pixel(8 + 2, 8 + 3)).isEqualTo(0xFF112233);
        canvas.undo();
        assertThat(canvas.pixel(10, 11)).isEqualTo(0xFF808080);
        canvas.redo();
        assertThat(canvas.pixel(10, 11)).isEqualTo(0xFF112233);
        assertThat(canvas.canRedo()).isFalse();
    }

    @Test
    void aStrokeThatChangesNothingIsNotAStep() {
        SkinCanvas canvas = blank();
        canvas.beginStroke();
        canvas.apply(spot(SkinPart.HEAD, false, Side.FRONT, 2, 3), stroke(Tool.BRUSH, 0x808080), shape);
        assertThat(canvas.endStroke()).isFalse();
        assertThat(canvas.canUndo()).isFalse();
        assertThat(canvas.version()).isZero();
    }

    @Test
    void aWideBrushStaysOnItsSide() {
        SkinCanvas canvas = blank();
        canvas.beginStroke();
        canvas.apply(spot(SkinPart.HEAD, false, Side.FRONT, 0, 0),
                new Stroke(Tool.BRUSH, 0xFF0000, 4, false, false, false), shape);
        // Left of the face in the picture is the side of the head, above it the top.
        assertThat(canvas.pixel(7, 8)).isEqualTo(0xFF808080);
        assertThat(canvas.pixel(8, 7)).isEqualTo(0xFF808080);
        assertThat(canvas.pixel(10, 10)).isEqualTo(0xFFFF0000);
        assertThat(canvas.pixel(11, 8)).isEqualTo(0xFF808080);
    }

    @Test
    void mirrorPaintsTheOtherArmOnItsOuterSide() {
        SkinCanvas canvas = blank();
        canvas.apply(spot(SkinPart.RIGHT_ARM, false, Side.RIGHT, 0, 5),
                new Stroke(Tool.BRUSH, 0x00FF00, 1, true, false, false), shape);
        Spot other = spot(SkinPart.LEFT_ARM, false, Side.LEFT, 3, 5);
        assertThat(canvas.color(other)).isEqualTo(0xFF00FF00);
    }

    @Test
    void fillColorsASideOrTheWholePart() {
        SkinCanvas canvas = blank();
        Spot front = spot(SkinPart.LEFT_LEG, false, Side.FRONT, 1, 1);
        canvas.apply(front, stroke(Tool.FILL, 0x0000FF), shape);
        assertThat(canvas.color(spot(SkinPart.LEFT_LEG, false, Side.FRONT, 3, 11))).isEqualTo(0xFF0000FF);
        assertThat(canvas.color(spot(SkinPart.LEFT_LEG, false, Side.BACK, 0, 0))).isEqualTo(0xFF808080);
        canvas.beginStroke();
        canvas.apply(front, new Stroke(Tool.FILL, 0x0000FF, 1, false, false, true), shape);
        assertThat(canvas.color(spot(SkinPart.LEFT_LEG, false, Side.BACK, 0, 0))).isEqualTo(0xFF0000FF);
        assertThat(canvas.color(spot(SkinPart.RIGHT_LEG, false, Side.BACK, 0, 0))).isEqualTo(0xFF808080);
        assertThat(canvas.color(spot(SkinPart.LEFT_LEG, true, Side.BACK, 0, 0))).isZero();
    }

    @Test
    void theBodyNeverGetsHoles() {
        SkinCanvas canvas = blank();
        canvas.apply(spot(SkinPart.BODY, false, Side.FRONT, 1, 1), stroke(Tool.ERASER, 0), shape);
        assertThat(canvas.color(spot(SkinPart.BODY, false, Side.FRONT, 1, 1))).isEqualTo(0xFF808080);
        Spot jacket = spot(SkinPart.BODY, true, Side.FRONT, 1, 1);
        canvas.beginStroke();
        canvas.apply(jacket, stroke(Tool.BRUSH, 0x445566), shape);
        canvas.beginStroke();
        canvas.apply(jacket, stroke(Tool.ERASER, 0), shape);
        assertThat(canvas.color(jacket)).isZero();
        assertThat(new SkinCanvas(64, 64, new int[64 * 64]).pixel(8, 8)).isEqualTo(0xFF000000);
    }

    @Test
    void shadingDoesNotPileUpWithinAStroke() {
        SkinCanvas canvas = blank();
        Spot spot = spot(SkinPart.BODY, false, Side.FRONT, 1, 1);
        canvas.beginStroke();
        canvas.apply(spot, stroke(Tool.SHADE, 0), shape);
        int once = canvas.color(spot);
        canvas.apply(spot, stroke(Tool.SHADE, 0), shape);
        assertThat(canvas.color(spot)).isEqualTo(once).isNotEqualTo(0xFF808080);
        canvas.beginStroke();
        canvas.apply(spot, stroke(Tool.SHADE, 0), shape);
        assertThat(canvas.color(spot) & 0xFF).isLessThan(once & 0xFF);
    }

    @Test
    void unevenColorStaysNearTheChosenOne() {
        SkinCanvas canvas = blank();
        canvas.apply(spot(SkinPart.BODY, false, Side.FRONT, 0, 0),
                new Stroke(Tool.FILL, 0x804020, 1, false, true, false), shape);
        var seen = new java.util.HashSet<Integer>();
        for (int row = 0; row < 12; row++) {
            for (int column = 0; column < 8; column++) {
                int color = canvas.color(spot(SkinPart.BODY, false, Side.FRONT, column, row));
                seen.add(color);
                assertThat(color >> 16 & 0xFF).isBetween(0x80 - 12, 0x80 + 12);
            }
        }
        assertThat(seen).hasSizeGreaterThan(8);
    }

    @Test
    void anOldSkinGetsItsLeftArmAndLegFromTheRightOnes() {
        int[] old = new int[64 * 32];
        Arrays.fill(old, 0xFF101010);
        // Outer edge of the right arm, seen from the front.
        old[20 * 64 + 44] = 0xFFAA0000;
        SkinCanvas canvas = new SkinCanvas(64, 32, old);
        assertThat(canvas.color(spot(SkinPart.RIGHT_ARM, false, Side.FRONT, 0, 0))).isEqualTo(0xFFAA0000);
        assertThat(canvas.color(spot(SkinPart.LEFT_ARM, false, Side.FRONT, 3, 0))).isEqualTo(0xFFAA0000);
        assertThat(canvas.color(spot(SkinPart.HEAD, true, Side.FRONT, 0, 0))).as("filled hat").isZero();
    }

    @Test
    void twiceAsDetailedSkinsArePaintedPixelByPixel() {
        int[] pixels = new int[128 * 128];
        Arrays.fill(pixels, 0xFF808080);
        SkinCanvas canvas = new SkinCanvas(128, 128, pixels);
        canvas.apply(spot(SkinPart.HEAD, false, Side.FRONT, 15, 15), stroke(Tool.BRUSH, 1), shape);
        assertThat(canvas.pixel(31, 31)).isEqualTo(0xFF000001);
        assertThat(canvas.pixel(30, 31)).isEqualTo(0xFF808080);
    }

    @Test
    void anotherPictureCanBeTakenBackAlsoWhenItIsMoreDetailed() {
        SkinCanvas canvas = blank();
        int[] pixels = new int[128 * 128];
        Arrays.fill(pixels, 0xFF123456);
        canvas.replace(new SkinCanvas(128, 128, pixels));
        assertThat(canvas.size()).isEqualTo(128);
        canvas.undo();
        assertThat(canvas.size()).isEqualTo(64);
        assertThat(canvas.pixel(10, 11)).isEqualTo(0xFF808080);
    }

    @Test
    void armsBecomeThinAndWideAgain() {
        SkinCanvas canvas = blank();
        assertThat(canvas.slim()).isFalse();
        canvas.beginStroke();
        canvas.apply(spot(SkinPart.RIGHT_ARM, false, Side.BACK, 0, 5), stroke(Tool.BRUSH, 0xFF0000), shape);
        canvas.setSlim(true);
        SkinShape thin = SkinShape.of(true);
        Spot back = new Spot(thin.face(SkinPart.RIGHT_ARM, false, Side.BACK), 0, 5);
        assertThat(canvas.color(back)).as("the sides move along").isEqualTo(0xFFFF0000);
        assertThat(canvas.pixel(54, 25)).as("only wide arms use this").isZero();
        assertThat(canvas.pixel(55, 25)).isZero();
        assertThat(canvas.pixel(4, 20)).as("a leg").isEqualTo(0xFF808080);

        canvas.setSlim(false);
        assertThat(canvas.color(spot(SkinPart.RIGHT_ARM, false, Side.BACK, 0, 5))).isEqualTo(0xFFFF0000);
        assertThat(canvas.color(spot(SkinPart.RIGHT_ARM, false, Side.BACK, 3, 5))).isEqualTo(0xFF808080);
        canvas.undo();
        assertThat(canvas.slim()).isTrue();
        assertThat(canvas.color(back)).isEqualTo(0xFFFF0000);
        canvas.undo();
        assertThat(canvas.slim()).isFalse();
    }

    @Test
    void aSkinForThinArmsIsRecognizedAlsoAfterItWasSaved() {
        SkinCanvas thin = blank().withArms(true);
        assertThat(thin.canUndo()).isFalse();
        int[] pixels = new int[64 * 64];
        for (int i = 0; i < pixels.length; i++) pixels[i] = thin.pixel(i % 64, i / 64);
        assertThat(new SkinCanvas(64, 64, pixels).slim()).isTrue();

        // Skins of accounts can have leftovers where only wide arms have pixels.
        int[] full = new int[64 * 64];
        Arrays.fill(full, 0xFF808080);
        assertThat(new SkinCanvas(64, 64, full, true).pixel(54, 20)).isZero();
    }

    @Test
    void offersTheColorsOfTheSkin() {
        SkinCanvas canvas = blank();
        canvas.apply(spot(SkinPart.HEAD, false, Side.FRONT, 0, 0), stroke(Tool.FILL, 0xFF0000), shape);
        assertThat(canvas.mainColors(8, shape)).containsExactly(0x808080, 0xFF0000);
    }
}
