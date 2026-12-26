package com.storynpcs.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.editor.skin.SkinCanvas;
import com.storynpcs.editor.skin.SkinCanvas.Stroke;
import com.storynpcs.editor.skin.SkinCanvas.Tool;
import com.storynpcs.editor.skin.SkinFace;
import com.storynpcs.editor.skin.SkinPart;
import com.storynpcs.editor.skin.SkinShape;
import com.storynpcs.editor.skin.SkinShape.Layer;
import com.storynpcs.editor.skin.SkinShape.Spot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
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
        ResourceLocation texture();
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
    /** Flattens the model, so that it stays between the panel and the tooltips. */
    private static final float DEPTH = 0.1f;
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
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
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
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button != heldButton) return false;
        if (painting) {
            // The mouse jumps over pixels when it moves fast.
            int steps = (int) Math.ceil(Math.max(Math.abs(mouseX - lastX), Math.abs(mouseY - lastY))
                    / Math.max(0.5, unit() / host.canvas().scale() / 2));
            for (int i = 1; i <= Math.min(steps, 400); i++) {
                Spot spot = at(lastX + (mouseX - lastX) * i / steps, lastY + (mouseY - lastY) * i / steps);
                if (spot != null) paint(spot);
            }
        } else if (heldButton == 2 || net.minecraft.client.gui.screens.Screen.hasShiftDown()) {
            pan(mouseX - lastX, mouseY - lastY);
        } else {
            yaw = (yaw - (float) (mouseX - lastX) * 1.5f) % 360;
            pitch = net.minecraft.util.Mth.clamp(pitch + (float) (mouseY - lastY) * 1.5f, -90, 90);
        }
        lastX = mouseX;
        lastY = mouseY;
        return true;
    }

    private void pan(double x, double y) {
        panX = net.minecraft.util.Mth.clamp(panX + (float) x, -width * zoom / 2, width * zoom / 2);
        panY = net.minecraft.util.Mth.clamp(panY + (float) y, -height * zoom / 2, height * zoom / 2);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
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
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        float before = zoom;
        zoom = net.minecraft.util.Mth.clamp(zoom * (float) Math.pow(1.2, scrollY), 1, MAX_ZOOM);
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
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(getX(), getY(), getX() + width, getY() + height, UiTheme.FIELD_BG);
        graphics.renderOutline(getX(), getY(), width, height, UiTheme.BORDER);
        if (host.canvas() == null) return;
        graphics.enableScissor(getX() + 1, getY() + 1, getX() + width - 1, getY() + height - 1);
        graphics.flush();
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(centerX(), centerY(), 120);
        pose.scale(1, 1, DEPTH);
        // Towards the player is a higher z on the screen, but a lower one on the model.
        pose.scale(unit(), unit(), -unit());
        pose.mulPose(turned());
        pose.translate(0, -MODEL_HEIGHT / 2, 0);
        Matrix4f place = pose.last().pose();
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        drawSkin(place);
        Spot under = !active || heldButton >= 0 && !painting ? null : at(mouseX, mouseY);
        if (under != null) drawMarks(place, host.canvas().reach(under, host.stroke(), host.shape()));
        RenderSystem.enableCull();
        pose.popPose();
        graphics.disableScissor();
    }

    private void drawSkin(Matrix4f place) {
        RenderSystem.setShaderTexture(0, host.texture());
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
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
                corner(buffer, place, face, across, down, 0)
                        .uv((face.u() + across * face.columns()) / 64f, (face.v() + down * face.rows()) / 64f)
                        .color(light).endVertex();
            }
        }
        BufferUploader.drawWithShader(buffer.end());
    }

    /** Frames the pixels that a click would change, filled with the color they would get. */
    private void drawMarks(Matrix4f place, List<Spot> spots) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        Stroke stroke = host.stroke();
        boolean colored = stroke.tool() == Tool.BRUSH || stroke.tool() == Tool.FILL;
        for (Spot spot : spots) {
            if (!host.shownParts().contains(spot.face().part())) continue;
            mark(buffer, place, spot, 0, LIFT, MARK);
            if (colored) mark(buffer, place, spot, 0.15f, 2 * LIFT, 0xFF000000 | stroke.color());
        }
        BufferUploader.drawWithShader(buffer.end());
    }

    private void mark(BufferBuilder buffer, Matrix4f place, Spot spot, float inset, float lift, int color) {
        float columns = spot.face().columns() * host.canvas().scale();
        float rows = spot.face().rows() * host.canvas().scale();
        for (int i = 0; i < 4; i++) {
            float across = i == 1 || i == 2 ? 1 - inset : inset;
            float down = i >= 2 ? 1 - inset : inset;
            corner(buffer, place, spot.face(), (spot.column() + across) / columns, (spot.row() + down) / rows, lift)
                    .color(color).endVertex();
        }
    }

    private static com.mojang.blaze3d.vertex.VertexConsumer corner(BufferBuilder buffer, Matrix4f place, SkinFace face,
                                                                   float across, float down, float lift) {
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
        return buffer.vertex(place, x, y, z);
    }

    @Override
    public void playDownSound(net.minecraft.client.sounds.SoundManager sounds) {}

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
}
