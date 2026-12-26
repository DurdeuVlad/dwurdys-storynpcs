package com.storynpcs.client.gui;

import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.editor.skin.SkinCanvas;
import com.storynpcs.editor.skin.SkinCanvas.Stroke;
import com.storynpcs.editor.skin.SkinCanvas.Tool;
import com.storynpcs.editor.skin.SkinFace;
import com.storynpcs.editor.skin.SkinPart;
import com.storynpcs.editor.skin.SkinShape;
import com.storynpcs.editor.skin.SkinShape.Layer;
import com.storynpcs.editor.skin.SkinShape.Spot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;
import java.util.Set;

/**
 * The player model that is painted on. Drawn from {@link SkinShape} and not
 * with the game's renderer, so that what is under the mouse is exactly the
 * pixel that gets the paint.
 */
final class SkinView extends AbstractWidget {

    /** What the screen around it decides. */
    interface Host {
        SkinCanvas canvas();
        Identifier texture();
        SkinShape shape();
        Layer layer();
        Set<SkinPart> shownParts();
        Stroke stroke();
        void picked(int color);
        /** After every change of the picture. */
        void painted();
        void strokeEnded();
    }

    private static final float MODEL_HEIGHT = 32;
    private static final float MODEL_ROOM = 36;
    private static final float MAX_ZOOM = 8;
    /** Lifts the marks under the mouse off the surface, in model units. */
    private static final float LIFT = 0.04f;
    private static final int MARK = 0x90FFFFFF;

    private final Host host;
    private float yaw = 25;
    private float pitch = -12;
    private float zoom = 1;
    private float panX;
    private float panY;
    private int heldButton = -1;
    private boolean painting;
    private double lastX;
    private double lastY;

    SkinView(Host host) {
        super(0, 0, 0, 0, Component.translatable("gui.storynpcs.skin.model"));
        this.host = host;
    }

    // ---- where things are ----

    private float unit() { return Math.min(height / MODEL_ROOM, width / 20f) * zoom; }
    private float centerX() { return getX() + width / 2f + panX; }
    private float centerY() { return getY() + height / 2f + panY; }

    private Quaternionf turned() {
        return new Quaternionf().rotateX((float) Math.toRadians(pitch)).rotateY((float) Math.toRadians(yaw));
    }

    /** The pixel under the mouse, or null beside the model. */
    private Spot at(double mouseX, double mouseY) {
        if (!isMouseOver(mouseX, mouseY)) return null;
        Quaternionf back = turned().conjugate();
        Vector3f from = back.transform(new Vector3f((float) (mouseX - centerX()) / unit(),
                (float) (mouseY - centerY()) / unit(), -100)).add(0, MODEL_HEIGHT / 2, 0);
        Vector3f sight = back.transform(new Vector3f(0, 0, 1));
        return host.shape().find(host.canvas(), host.layer(), host.shownParts(),
                from.x, from.y, from.z, sight.x, sight.y, sight.z);
    }

    // ---- input ----

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (!active || !isMouseOver(mouseX, mouseY) || heldButton >= 0 || button > 2) return false;
        heldButton = button;
        lastX = mouseX;
        lastY = mouseY;
        Spot spot = button == 0 ? at(mouseX, mouseY) : null;
        if (spot == null) return true;
        if (host.stroke().tool() == Tool.PICK) {
            if (host.canvas().color(spot) >>> 24 != 0) host.picked(host.canvas().color(spot) & 0xFFFFFF);
            return true;
        }
        painting = true;
        host.canvas().beginStroke();
        paint(spot);
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (button != heldButton) return false;
        if (painting) {
            // The mouse jumps over pixels when it moves fast.
            int steps = (int) Math.ceil(Math.max(Math.abs(mouseX - lastX), Math.abs(mouseY - lastY))
                    / Math.max(0.5, unit() / host.canvas().scale() / 2));
            for (int i = 1; i <= Math.min(steps, 400); i++) {
                Spot spot = at(lastX + (mouseX - lastX) * i / steps, lastY + (mouseY - lastY) * i / steps);
                if (spot != null) paint(spot);
            }
        } else if (heldButton == 2 || net.minecraft.client.Minecraft.getInstance().hasShiftDown()) {
            pan(mouseX - lastX, mouseY - lastY);
        } else {
            yaw = (yaw - (float) (mouseX - lastX) * 1.5f) % 360;
            pitch = Math.clamp(pitch + (float) (mouseY - lastY) * 1.5f, -90, 90);
        }
        lastX = mouseX;
        lastY = mouseY;
        return true;
    }

    private void pan(double x, double y) {
        panX = Math.clamp(panX + (float) x, -width * zoom / 2, width * zoom / 2);
        panY = Math.clamp(panY + (float) y, -height * zoom / 2, height * zoom / 2);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (button != heldButton) return false;
        release();
        return true;
    }

    /** Ends whatever the mouse was doing. */
    void release() {
        heldButton = -1;
        if (!painting) return;
        painting = false;
        host.canvas().endStroke();
        host.strokeEnded();
    }

    boolean isHeld() { return heldButton >= 0; }

    private void paint(Spot spot) {
        int before = host.canvas().version();
        host.canvas().apply(spot, host.stroke(), host.shape());
        if (host.canvas().version() != before) host.painted();
    }

    /** Zooms towards the mouse. */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        float before = zoom;
        zoom = Math.clamp(zoom * (float) Math.pow(1.2, scrollY), 1, MAX_ZOOM);
        if (zoom == 1) {
            panX = panY = 0;
            return true;
        }
        float grown = zoom / before - 1;
        pan(-(mouseX - centerX()) * grown, -(mouseY - centerY()) * grown);
        return true;
    }

    // ---- drawing ----

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(getX(), getY(), getX() + width, getY() + height, UiTheme.FIELD_BG);
        graphics.outline(getX(), getY(), width, height, UiTheme.BORDER);
        if (host.canvas() == null) return;
        SkinModelRenderer.Picture model = SkinModelRenderer.picture(host.texture(), unit(), turned(),
                centerX() - getX() - width / 2f, centerY() - getY() - height / 2f,
                new ScreenRectangle(getX() + 1, getY() + 1, width - 2, height - 2));
        addSkin(model);
        Spot under = !active || heldButton >= 0 && !painting ? null : at(mouseX, mouseY);
        if (under != null) addMarks(model, host.canvas().reach(under, host.stroke(), host.shape()));
        model.show(graphics);
    }

    private void addSkin(SkinModelRenderer.Picture model) {
        for (SkinFace face : host.shape().faces()) {
            if (!host.shownParts().contains(face.part()) || face.clothes() && host.layer() == Layer.BODY) continue;
            // Front and back show the colors as they are; the rest only tells the sides apart.
            int light = switch (face.side()) {
                case FRONT, BACK, TOP -> 0xFFFFFFFF;
                case LEFT, RIGHT -> 0xFFDCDCDC;
                case BOTTOM -> 0xFFB8B8B8;
            };
            for (int i = 0; i < 4; i++) {
                float across = i == 1 || i == 2 ? 1 : 0;
                float down = i >= 2 ? 1 : 0;
                model.skin(corner(face, across, down, 0), (face.u() + across * face.columns()) / 64f,
                        (face.v() + down * face.rows()) / 64f, light);
            }
        }
    }

    /** Frames the pixels that a click would change, filled with the color they would get. */
    private void addMarks(SkinModelRenderer.Picture model, List<Spot> spots) {
        Stroke stroke = host.stroke();
        boolean colored = stroke.tool() == Tool.BRUSH || stroke.tool() == Tool.FILL;
        for (Spot spot : spots) {
            if (!host.shownParts().contains(spot.face().part())) continue;
            mark(model, spot, 0, LIFT, MARK);
            if (colored) mark(model, spot, 0.15f, 2 * LIFT, 0xFF000000 | stroke.color());
        }
    }

    private void mark(SkinModelRenderer.Picture model, Spot spot, float inset, float lift, int color) {
        float columns = spot.face().columns() * host.canvas().scale();
        float rows = spot.face().rows() * host.canvas().scale();
        for (int i = 0; i < 4; i++) {
            float across = i == 1 || i == 2 ? 1 - inset : inset;
            float down = i >= 2 ? 1 - inset : inset;
            model.mark(corner(spot.face(), (spot.column() + across) / columns, (spot.row() + down) / rows, lift), color);
        }
    }

    private static Vector3f corner(SkinFace face, float across, float down, float lift) {
        float x = face.x() + across * face.acrossX();
        float y = face.y() + down * face.downY();
        float z = face.z() + across * face.acrossZ() + down * face.downZ();
        switch (face.side()) {
            case FRONT -> z -= lift;
            case BACK -> z += lift;
            case RIGHT -> x -= lift;
            case LEFT -> x += lift;
            case TOP -> y -= lift;
            case BOTTOM -> y += lift;
        }
        return new Vector3f(x, y - MODEL_HEIGHT / 2, z);
    }

    @Override
    public void playDownSound(net.minecraft.client.sounds.SoundManager sounds) {}

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
}
