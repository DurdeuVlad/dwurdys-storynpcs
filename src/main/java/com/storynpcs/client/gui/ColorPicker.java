package com.storynpcs.client.gui;

import net.minecraft.client.input.MouseButtonEvent;
import com.storynpcs.client.ui.UiTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.List;
import java.util.function.IntConsumer;

/** Chooses a color: paler to stronger and light to dark in the field, the hue in the bar, and ready colors below. */
final class ColorPicker extends AbstractWidget {

    private static final int HUE_H = 9;
    private static final int GAP = 3;
    private static final int PER_ROW = 8;
    private static final int SWATCH_ROWS = 3;

    private enum Area { FIELD, HUE, SWATCHES }

    private final IntConsumer onChange;
    private float hue;
    private float strength;
    private float light = 1;
    private int color;
    private List<Integer> swatches = List.of();
    private Area held;

    ColorPicker(int color, IntConsumer onChange) {
        super(0, 0, 0, 0, Component.translatable("gui.storynpcs.skin.color"));
        this.onChange = onChange;
        setColor(color);
    }

    int color() { return color; }

    void setColor(int rgb) {
        color = rgb & 0xFFFFFF;
        int red = color >> 16, green = color >> 8 & 0xFF, blue = color & 0xFF;
        int most = Math.max(red, Math.max(green, blue));
        int spread = most - Math.min(red, Math.min(green, blue));
        light = most / 255f;
        strength = most == 0 ? 0 : (float) spread / most;
        if (spread == 0) return; // gray has no hue, so the bar stays where it is
        float sixth = most == red ? (float) (green - blue) / spread
                : most == green ? 2 + (float) (blue - red) / spread : 4 + (float) (red - green) / spread;
        hue = Mth.positiveModulo(sixth / 6, 1f);
    }

    void setSwatches(List<Integer> colors) { swatches = colors; }

    static int swatchCount() { return PER_ROW * SWATCH_ROWS; }

    private int swatchSize() { return width / PER_ROW; }
    private int swatchTop() { return getY() + height - swatchSize() * SWATCH_ROWS; }
    private int hueTop() { return swatchTop() - GAP - HUE_H; }
    private int fieldH() { return hueTop() - GAP - getY(); }

    private static int hsv(float hue, float strength, float light) {
        return Mth.hsvToRgb(Math.min(hue, 0.9999f), strength, light) & 0xFFFFFF;
    }

    // ---- input ----

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        held = mouseY < getY() + fieldH() ? Area.FIELD : mouseY < hueTop() + HUE_H ? Area.HUE : Area.SWATCHES;
        if (held == Area.SWATCHES) {
            int index = ((int) mouseY - swatchTop()) / swatchSize() * PER_ROW
                    + Math.min(PER_ROW - 1, ((int) mouseX - getX()) / swatchSize());
            if (mouseY >= swatchTop() && index < swatches.size()) {
                setColor(swatches.get(index));
                onChange.accept(color);
            }
            return;
        }
        choose(mouseX, mouseY);
    }

    @Override
    protected void onDrag(MouseButtonEvent event, double dragX, double dragY) {
        if (held == Area.FIELD || held == Area.HUE) choose(event.x(), event.y());
    }

    private void choose(double mouseX, double mouseY) {
        float across = Mth.clamp((float) (mouseX - getX()) / (width - 1), 0, 1);
        if (held == Area.HUE) {
            hue = across;
        } else {
            strength = across;
            light = 1 - Mth.clamp((float) (mouseY - getY()) / (fieldH() - 1), 0, 1);
        }
        color = hsv(hue, strength, light);
        onChange.accept(color);
    }

    // ---- drawing ----

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        int bottom = getY() + fieldH();
        for (int x = 0; x < width; x++) {
            float across = x / (float) (width - 1);
            graphics.fillGradient(getX() + x, getY(), getX() + x + 1, bottom,
                    0xFF000000 | hsv(hue, across, 1), 0xFF000000);
            graphics.fill(getX() + x, hueTop(), getX() + x + 1, hueTop() + HUE_H, 0xFF000000 | hsv(across, 1, 1));
        }
        int markX = getX() + Math.round(strength * (width - 1));
        int markY = getY() + Math.round((1 - light) * (fieldH() - 1));
        graphics.outline(markX - 2, markY - 2, 5, 5, 0xFF000000);
        graphics.outline(markX - 1, markY - 1, 3, 3, 0xFFFFFFFF);
        int hueX = getX() + Math.round(hue * (width - 1));
        graphics.outline(hueX - 1, hueTop() - 1, 3, HUE_H + 2, 0xFFFFFFFF);
        int size = swatchSize();
        for (int i = 0; i < swatches.size() && i < swatchCount(); i++) {
            int x = getX() + i % PER_ROW * size;
            int y = swatchTop() + i / PER_ROW * size;
            graphics.fill(x, y, x + size - 1, y + size - 1, 0xFF000000 | swatches.get(i));
            boolean over = mouseX >= x && mouseX < x + size && mouseY >= y && mouseY < y + size;
            graphics.outline(x, y, size - 1, size - 1, swatches.get(i) == color ? UiTheme.ACCENT
                    : over ? UiTheme.TEXT : UiTheme.CONTROL_BORDER);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
}
