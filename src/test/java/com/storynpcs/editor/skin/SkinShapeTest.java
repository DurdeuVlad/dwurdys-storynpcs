package com.storynpcs.editor.skin;

import com.storynpcs.editor.skin.SkinFace.Side;
import com.storynpcs.editor.skin.SkinShape.Layer;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.core.Direction;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Field;
import java.util.EnumSet;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SkinShapeTest {

    private static final Map<SkinPart, String[]> NAMES = Map.of(
            SkinPart.HEAD, new String[] {"head", "hat"}, SkinPart.BODY, new String[] {"body", "jacket"},
            SkinPart.RIGHT_ARM, new String[] {"right_arm", "right_sleeve"},
            SkinPart.LEFT_ARM, new String[] {"left_arm", "left_sleeve"},
            SkinPart.RIGHT_LEG, new String[] {"right_leg", "right_pants"},
            SkinPart.LEFT_LEG, new String[] {"left_leg", "left_pants"});

    private static final Map<Side, Direction> SIDES = Map.of(Side.TOP, Direction.DOWN, Side.BOTTOM, Direction.UP,
            Side.FRONT, Direction.NORTH, Side.BACK, Direction.SOUTH, Side.RIGHT, Direction.WEST, Side.LEFT, Direction.EAST);

    /** Paint must land where the game will show it, so every corner is compared with the game's own model. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void everySideShowsTheSamePixelsAsInTheGame(boolean slim) throws ReflectiveOperationException {
        ModelPart root = LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, slim), 64, 64).bakeRoot();
        for (SkinFace face : SkinShape.of(slim).faces()) {
            String[] names = NAMES.get(face.part());
            ModelPart part = root.getChild(names[0]);
            // The clothes hang from the limb, at the same place.
            ModelPart painted = face.clothes() ? part.getChild(names[1]) : part;
            int corners = 0;
            for (Object polygon : (Object[]) get(painted.getRandomCube(
                    net.minecraft.util.RandomSource.create()), "polygons")) {
                if (!get(polygon, "normal").equals(SIDES.get(face.side()).getUnitVec3f())) continue;
                for (Object vertex : (Object[]) get(polygon, "vertices")) {
                    Vector3f pos = new Vector3f((float) get(vertex, "x"), (float) get(vertex, "y"), (float) get(vertex, "z"));
                    float across = ((float) get(vertex, "u") * 64 - face.u()) / face.columns();
                    float down = ((float) get(vertex, "v") * 64 - face.v()) / face.rows();
                    assertThat(across).as("%s u", face).isIn(0f, 1f);
                    assertThat(down).as("%s v", face).isIn(0f, 1f);
                    // The game moves the legs a tenth and the thin arms half a pixel.
                    assertThat(face.x() + across * face.acrossX()).as("%s x", face)
                            .isCloseTo(part.x + pos.x, org.assertj.core.data.Offset.offset(0.11f));
                    assertThat(face.y() + down * face.downY()).as("%s y", face)
                            .isCloseTo(part.y + pos.y + 8, org.assertj.core.data.Offset.offset(0.51f));
                    assertThat(face.z() + across * face.acrossZ() + down * face.downZ()).as("%s z", face)
                            .isCloseTo(part.z + pos.z, org.assertj.core.data.Offset.offset(0.01f));
                    corners++;
                }
            }
            assertThat(corners).as("%s", face).isEqualTo(4);
        }
    }

    private static Object get(Object from, String field) throws ReflectiveOperationException {
        Field found = from.getClass().getDeclaredField(field);
        found.setAccessible(true);
        return found.get(from);
    }

    @Test
    void theMouseFindsWhatOneSees() {
        SkinCanvas canvas = SkinCanvasTest.blank();
        SkinShape shape = SkinShape.of(false);
        var all = EnumSet.allOf(SkinPart.class);
        // Straight at the face, one pixel right of the middle and half way down.
        var spot = shape.find(canvas, Layer.ALL, all, 0.5f, 4.5f, -100, 0, 0, 1);
        assertThat(spot.face()).isEqualTo(shape.face(SkinPart.HEAD, false, Side.FRONT));
        assertThat(spot.column()).isEqualTo(4);
        assertThat(spot.row()).isEqualTo(4);
        assertThat(shape.find(canvas, Layer.CLOTHES, all, 0.5f, 4.5f, -100, 0, 0, 1).face().clothes()).isTrue();
        assertThat(shape.find(canvas, Layer.ALL, all, 30, 4.5f, -100, 0, 0, 1)).isNull();
        // With an arm out of the way, the side of the body is in front.
        all.remove(SkinPart.RIGHT_ARM);
        assertThat(shape.find(canvas, Layer.ALL, all, -100, 14, 0, 1, 0, 0).face())
                .isEqualTo(shape.face(SkinPart.BODY, false, Side.RIGHT));
    }

    @Test
    void clothesAreInFrontOnlyWhereThereAreAny() {
        SkinCanvas canvas = SkinCanvasTest.blank();
        SkinShape shape = SkinShape.of(false);
        var all = EnumSet.allOf(SkinPart.class);
        var hat = shape.find(canvas, Layer.CLOTHES, all, 0.5f, 4.5f, -100, 0, 0, 1);
        canvas.apply(hat, SkinCanvasTest.stroke(SkinCanvas.Tool.BRUSH, 0x123456), shape);
        assertThat(shape.find(canvas, Layer.ALL, all, 0.5f, 4.5f, -100, 0, 0, 1)).isEqualTo(hat);
        assertThat(shape.find(canvas, Layer.BODY, all, 0.5f, 4.5f, -100, 0, 0, 1).face().clothes()).isFalse();
    }
}
