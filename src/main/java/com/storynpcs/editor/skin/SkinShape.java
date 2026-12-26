package com.storynpcs.editor.skin;

import com.storynpcs.editor.skin.SkinFace.Side;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** The player model as painted on: which side shows which pixels. Checked against the game's own model in a test. */
public final class SkinShape {

    private static final SkinShape WIDE = new SkinShape(false);
    private static final SkinShape SLIM = new SkinShape(true);

    private final List<SkinFace> faces = new ArrayList<>();

    private SkinShape(boolean slim) {
        int arm = slim ? 3 : 4;
        part(SkinPart.HEAD, -4, 0, -4, 8, 8, 8, 0, 0, 32, 0, 0.5f);
        part(SkinPart.BODY, -4, 8, -2, 8, 12, 4, 16, 16, 16, 32, 0.25f);
        part(SkinPart.RIGHT_ARM, -4 - arm, 8, -2, arm, 12, 4, 40, 16, 40, 32, 0.25f);
        part(SkinPart.LEFT_ARM, 4, 8, -2, arm, 12, 4, 32, 48, 48, 48, 0.25f);
        part(SkinPart.RIGHT_LEG, -4, 20, -2, 4, 12, 4, 0, 16, 0, 32, 0.25f);
        part(SkinPart.LEFT_LEG, 0, 20, -2, 4, 12, 4, 16, 48, 0, 48, 0.25f);
    }

    public static SkinShape of(boolean slim) { return slim ? SLIM : WIDE; }

    public List<SkinFace> faces() { return List.copyOf(faces); }

    public SkinFace face(SkinPart part, boolean clothes, Side side) {
        return faces.stream().filter(f -> f.part() == part && f.clothes() == clothes && f.side() == side)
                .findFirst().orElseThrow();
    }

    /** The side that shows the same pixel in a mirror. */
    SkinFace mirrored(SkinFace face) {
        return face(face.part().mirrored(), face.clothes(), face.side().mirrored());
    }

    private void part(SkinPart part, float x, float y, float z, int w, int h, int d,
                      int bodyU, int bodyV, int clothesU, int clothesV, float puff) {
        box(part, false, x, y, z, w, h, d, bodyU, bodyV, 0);
        box(part, true, x, y, z, w, h, d, clothesU, clothesV, puff);
    }

    private void box(SkinPart part, boolean clothes, float x, float y, float z, int w, int h, int d,
                     int u, int v, float puff) {
        float x0 = x - puff, y0 = y - puff, z0 = z - puff;
        float x1 = x + w + puff, y1 = y + h + puff, z1 = z + d + puff;
        float wide = x1 - x0, high = y1 - y0, deep = z1 - z0;
        faces.add(new SkinFace(part, clothes, Side.TOP, u + d, v, w, d, x0, y0, z1, wide, 0, 0, -deep));
        faces.add(new SkinFace(part, clothes, Side.BOTTOM, u + d + w, v, w, d, x0, y1, z1, wide, 0, 0, -deep));
        faces.add(new SkinFace(part, clothes, Side.RIGHT, u, v + d, d, h, x0, y0, z1, 0, -deep, high, 0));
        faces.add(new SkinFace(part, clothes, Side.FRONT, u + d, v + d, w, h, x0, y0, z0, wide, 0, high, 0));
        faces.add(new SkinFace(part, clothes, Side.LEFT, u + d + w, v + d, d, h, x1, y0, z0, 0, deep, high, 0));
        faces.add(new SkinFace(part, clothes, Side.BACK, u + 2 * d + w, v + d, w, h, x1, y0, z1, -wide, 0, high, 0));
    }

    /** What a brush can reach. */
    public enum Layer { ALL, BODY, CLOTHES }

    /** A pixel of a side, in the resolution of the skin. */
    public record Spot(SkinFace face, int column, int row) {}

    /**
     * The pixel in front along a line of sight. With {@link Layer#ALL} that is
     * what one sees: clothes where there are any, otherwise the body.
     *
     * @return null when the line meets nothing to paint on
     */
    public Spot find(SkinCanvas canvas, Layer layer, Set<SkinPart> shown,
                     float ox, float oy, float oz, float dx, float dy, float dz) {
        Spot nearest = null;
        float distance = Float.MAX_VALUE;
        for (SkinFace face : faces) {
            if (!shown.contains(face.part())) continue;
            if (layer != Layer.ALL && face.clothes() != (layer == Layer.CLOTHES)) continue;
            SkinFace.Meeting meeting = face.meet(ox, oy, oz, dx, dy, dz);
            if (meeting == null || meeting.distance() >= distance) continue;
            Spot spot = new Spot(face, (int) (meeting.across() * face.columns() * canvas.scale()),
                    (int) (meeting.down() * face.rows() * canvas.scale()));
            if (layer == Layer.ALL && face.clothes() && canvas.color(spot) >>> 24 == 0) continue;
            nearest = spot;
            distance = meeting.distance();
        }
        return nearest;
    }
}
