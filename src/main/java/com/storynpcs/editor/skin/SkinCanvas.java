package com.storynpcs.editor.skin;

import com.storynpcs.domain.skin.SkinPng;
import com.storynpcs.editor.skin.SkinShape.Spot;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A skin being painted: its pixels, the tools that change them, and undo. The
 * body is always opaque, as the game demands of every skin; only the outer
 * layer, the clothes, can have holes.
 */
public final class SkinCanvas {

    public enum Tool { BRUSH, FILL, SHADE, ERASER, PICK }

    /** How a tool works right now. */
    public record Stroke(Tool tool, int color, int size, boolean mirrored, boolean rough, boolean alternate) {}

    private static final int MAX_UNDO = 60;
    private static final float SHADE = 0.12f;
    private static final float ROUGHNESS = 0.07f;

    /** What undo goes back to. */
    private record State(int size, int[] pixels, boolean slim) {}

    private int size;
    private int[] pixels;
    /** Whether it is laid out for arms that are three pixels wide instead of four. */
    private boolean slim;
    private final Deque<State> undo = new ArrayDeque<>();
    private final Deque<State> redo = new ArrayDeque<>();
    /** Pixels the current stroke has been over, so that shading does not pile up. */
    private final Set<Integer> touched = new HashSet<>();
    private int[] beforeStroke;
    private int version;

    /** @param argb a picture of a size that {@link SkinPng#isSkinSize} accepts */
    public SkinCanvas(int width, int height, int[] argb) {
        this(width, height, argb, looksSlim(width, height, argb));
    }

    /** @param slim whether the picture was made for thin arms */
    public SkinCanvas(int width, int height, int[] argb, boolean slim) {
        this.size = width;
        this.slim = slim;
        this.pixels = readable(width, height, argb, slim);
    }

    /**
     * A picture as the game shows it: a body without holes, and arms and legs
     * for both sides also when the skin is from before 2014 and has one of each.
     */
    private static int[] readable(int width, int height, int[] argb, boolean slim) {
        if (!SkinPng.isSkinSize(width, height) || argb.length != width * height) {
            throw new IllegalArgumentException("Not a skin: " + width + "x" + height);
        }
        int[] pixels = Arrays.copyOf(argb, width * width);
        int scale = width / 64;
        if (height < width) {
            // The one arm and leg of an old skin are the right ones.
            mirror(pixels, SkinPart.RIGHT_LEG);
            mirror(pixels, SkinPart.RIGHT_ARM);
            // Old skins filled the unused hat with one solid color.
            boolean solid = true;
            for (int y = 0; y < 16 && solid; y++) {
                for (int x = 32; x < 64; x++) solid &= pixels[y * width + x] >>> 24 >= 128;
            }
            if (solid) for (int y = 0; y < 16; y++) Arrays.fill(pixels, y * width + 32, y * width + 64, 0);
        }
        // What only wide arms use stays empty, which is how others can tell the two kinds apart.
        if (slim) copyArms(pixels.clone(), pixels, width, true, true);
        for (SkinFace face : SkinShape.of(slim).faces()) {
            if (face.clothes()) continue;
            for (int y = face.v() * scale; y < (face.v() + face.rows()) * scale; y++) {
                for (int x = face.u() * scale; x < (face.u() + face.columns()) * scale; x++) {
                    pixels[y * width + x] |= 0xFF000000;
                }
            }
        }
        return pixels;
    }

    /** Skins with thin arms leave the pixels empty that the wide arms need. */
    private static boolean looksSlim(int width, int height, int[] argb) {
        int scale = width / 64;
        return SkinPng.isSkinSize(width, height) && width == height
                && argb[20 * scale * width + 54 * scale] >>> 24 == 0;
    }

    /** Moves the sides of both arms to where the other kind of arm has them; a new column repeats the last one. */
    private static void copyArms(int[] from, int[] to, int size, boolean fromSlim, boolean toSlim) {
        int scale = size / 64;
        for (SkinFace face : SkinShape.of(false).faces()) {
            if (!isArm(face)) continue;
            for (int y = face.v() * scale; y < (face.v() + face.rows()) * scale; y++) {
                Arrays.fill(to, y * size + face.u() * scale, y * size + (face.u() + face.columns()) * scale, 0);
            }
        }
        for (SkinFace face : SkinShape.of(toSlim).faces()) {
            if (!isArm(face)) continue;
            SkinFace source = SkinShape.of(fromSlim).face(face.part(), face.clothes(), face.side());
            for (int row = 0; row < face.rows() * scale; row++) {
                for (int column = 0; column < face.columns() * scale; column++) {
                    int taken = Math.min(column, source.columns() * scale - 1);
                    to[(face.v() * scale + row) * size + face.u() * scale + column] =
                            from[(source.v() * scale + row) * size + source.u() * scale + taken];
                }
            }
        }
    }

    private static boolean isArm(SkinFace face) {
        return face.part() == SkinPart.RIGHT_ARM || face.part() == SkinPart.LEFT_ARM;
    }

    private static void mirror(int[] pixels, SkinPart part) {
        SkinShape shape = SkinShape.of(false);
        for (SkinFace.Side side : SkinFace.Side.values()) {
            SkinFace from = shape.face(part, false, side);
            SkinFace to = shape.mirrored(from);
            for (int row = 0; row < from.rows(); row++) {
                for (int column = 0; column < from.columns(); column++) {
                    pixels[(to.v() + row) * 64 + to.u() + to.columns() - 1 - column] =
                            pixels[(from.v() + row) * 64 + from.u() + column];
                }
            }
        }
    }

    public int size() { return size; }
    public boolean slim() { return slim; }

    /** Gives the figure thin or wide arms, as one step that can be undone. */
    public void setSlim(boolean slim) {
        if (slim == this.slim) return;
        endStroke();
        remember(pixels);
        int[] changed = pixels.clone();
        copyArms(pixels, changed, size, this.slim, slim);
        pixels = changed;
        this.slim = slim;
        version++;
    }

    /** This picture for the other kind of arms, as a painting of its own that nothing was done to yet. */
    public SkinCanvas withArms(boolean slim) {
        if (slim == this.slim) return this;
        int[] changed = pixels.clone();
        copyArms(pixels, changed, size, this.slim, slim);
        return new SkinCanvas(size, size, changed, slim);
    }
    /** Pixels per pixel of a normal skin. */
    public int scale() { return size / 64; }
    public int pixel(int x, int y) { return pixels[y * size + x]; }
    public byte[] toPng() { return SkinPng.encode(size, pixels); }

    /** Grows with every change, also with undo. */
    public int version() { return version; }

    public int color(Spot spot) { return pixels[index(spot.face(), spot.column(), spot.row())]; }

    private int index(SkinFace face, int column, int row) {
        return (face.v() * scale() + row) * size + face.u() * scale() + column;
    }

    // ---- painting ----

    public void beginStroke() {
        endStroke();
        beforeStroke = pixels.clone();
        touched.clear();
    }

    /** @return whether the stroke changed anything */
    public boolean endStroke() {
        boolean changed = beforeStroke != null && !Arrays.equals(beforeStroke, pixels);
        if (changed) remember(beforeStroke);
        beforeStroke = null;
        return changed;
    }

    private void remember(int[] before) {
        undo.push(new State(size, before, slim));
        if (undo.size() > MAX_UNDO) undo.removeLast();
        redo.clear();
    }

    /** Every pixel that a tool at {@code spot} would change; the outline under the mouse. */
    public List<Spot> reach(Spot spot, Stroke stroke, SkinShape shape) {
        List<Spot> spots = new ArrayList<>();
        if (stroke.tool() == Tool.FILL) {
            for (SkinFace face : shape.faces()) {
                if (face.part() != spot.face().part() || face.clothes() != spot.face().clothes()) continue;
                if (face != spot.face() && !stroke.alternate()) continue;
                addArea(spots, face, 0, 0, face.columns() * scale(), face.rows() * scale());
            }
        } else {
            int width = stroke.tool() == Tool.PICK ? 1 : Math.max(1, stroke.size());
            int column = spot.column() - (width - 1) / 2;
            int row = spot.row() - (width - 1) / 2;
            addArea(spots, spot.face(), column, row, column + width, row + width);
        }
        if (stroke.mirrored() && stroke.tool() != Tool.PICK) {
            for (Spot one : List.copyOf(spots)) {
                spots.add(new Spot(shape.mirrored(one.face()),
                        one.face().columns() * scale() - 1 - one.column(), one.row()));
            }
        }
        if (stroke.tool() == Tool.ERASER) spots.removeIf(one -> !one.face().clothes());
        return spots;
    }

    private void addArea(List<Spot> spots, SkinFace face, int left, int top, int right, int bottom) {
        for (int row = Math.max(0, top); row < Math.min(face.rows() * scale(), bottom); row++) {
            for (int column = Math.max(0, left); column < Math.min(face.columns() * scale(), right); column++) {
                spots.add(new Spot(face, column, row));
            }
        }
    }

    /** Uses a tool at one place; between {@link #beginStroke} and {@link #endStroke}. */
    public void apply(Spot spot, Stroke stroke, SkinShape shape) {
        if (stroke.tool() == Tool.PICK) return;
        for (Spot one : reach(spot, stroke, shape)) {
            int index = index(one.face(), one.column(), one.row());
            if (!touched.add(index)) continue;
            int now = pixels[index];
            int next = switch (stroke.tool()) {
                case ERASER -> 0;
                // There is nothing to shade in a hole.
                case SHADE -> now >>> 24 == 0 ? now : lit(now, stroke.alternate() ? SHADE : -SHADE);
                default -> stroke.rough() ? lit(stroke.color(), grain(index)) : 0xFF000000 | stroke.color();
            };
            if (next == now) continue;
            pixels[index] = next;
            version++;
        }
    }

    /** Evenly spread between minus and plus the roughness, and the same each time for a pixel. */
    private static float grain(int index) {
        int hash = index * 0x9E3779B9;
        hash ^= hash >>> 15;
        hash *= 0x85EBCA6B;
        hash ^= hash >>> 13;
        return ((hash & 0xFFFF) / 65535f * 2 - 1) * ROUGHNESS;
    }

    /** Darker below zero, lighter above; black can be lightened too. */
    private static int lit(int color, float amount) {
        int result = 0xFF;
        for (int shift = 16; shift >= 0; shift -= 8) {
            float value = color >> shift & 0xFF;
            value += amount < 0 ? value * amount : (255 - value) * amount;
            result = result << 8 | Math.max(0, Math.min(255, Math.round(value)));
        }
        return result;
    }

    /** Takes over a whole other picture, as one step that can be undone. */
    public void replace(SkinCanvas other) {
        endStroke();
        remember(pixels);
        size = other.size;
        pixels = other.pixels.clone();
        slim = other.slim;
        version++;
    }

    public boolean canUndo() { return !undo.isEmpty(); }
    public boolean canRedo() { return !redo.isEmpty(); }
    public void undo() { step(undo, redo); }
    public void redo() { step(redo, undo); }

    private void step(Deque<State> from, Deque<State> to) {
        endStroke();
        if (from.isEmpty()) return;
        to.push(new State(size, pixels, slim));
        State state = from.pop();
        size = state.size();
        pixels = state.pixels();
        slim = state.slim();
        version++;
    }

    // ---- colors ----

    /** The colors this skin uses most, no two of them nearly the same. */
    public List<Integer> mainColors(int count, SkinShape shape) {
        Map<Integer, Integer> uses = new HashMap<>();
        for (SkinFace face : shape.faces()) {
            for (int row = 0; row < face.rows() * scale(); row++) {
                for (int column = 0; column < face.columns() * scale(); column++) {
                    int color = pixels[index(face, column, row)];
                    if (color >>> 24 != 0) uses.merge(color & 0xFFFFFF, 1, Integer::sum);
                }
            }
        }
        List<Integer> byUse = new ArrayList<>(uses.keySet());
        byUse.sort(Comparator.comparing((Integer color) -> -uses.get(color)).thenComparing(color -> color));
        List<Integer> chosen = new ArrayList<>();
        for (int color : byUse) {
            if (chosen.size() == count) break;
            if (chosen.stream().allMatch(other -> difference(color, other) > 36)) chosen.add(color);
        }
        return chosen;
    }

    private static int difference(int a, int b) {
        return Math.abs((a >> 16 & 0xFF) - (b >> 16 & 0xFF)) + Math.abs((a >> 8 & 0xFF) - (b >> 8 & 0xFF))
                + Math.abs((a & 0xFF) - (b & 0xFF));
    }
}
