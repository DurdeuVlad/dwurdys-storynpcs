package com.storynpcs.client.gui.animation;

import com.storynpcs.client.ui.UiTheme;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;

/**
 * A slider with zero in the middle. Drag it, use the wheel or the arrow keys;
 * with shift it goes in single steps, and a right click sets it back to zero.
 */
final class TurnBar extends AbstractWidget {

    private static final int STEP = 5;
    private static final int KNOB_W = 4;

    private final int limit;
    private final String unit;
    private final DoubleSupplier value;
    private final IntConsumer onChange;
    private final Runnable onDone;

    /**
     * @param limit    the value at both ends
     * @param onChange gets every new value
     * @param onDone   called when the author lets go
     */
    TurnBar(int x, int y, int width, Component label, int limit, String unit, DoubleSupplier value,
            IntConsumer onChange, Runnable onDone) {
        super(x, y, width, UiTheme.BUTTON_H, label);
        this.limit = limit;
        this.unit = unit;
        this.value = value;
        this.onChange = onChange;
        this.onDone = onDone;
    }

    private void take(double mouseX) {
        double share = (mouseX - getX() - KNOB_W / 2.0) / (width - KNOB_W);
        int step = net.minecraft.client.Minecraft.getInstance().hasShiftDown() ? 1 : STEP;
        set((int) Math.round((share * 2 - 1) * limit / step) * step);
    }

    private void set(int wanted) { onChange.accept(Math.max(-limit, Math.min(limit, wanted))); }

    private void step(int direction) {
        set((int) Math.round(value.getAsDouble()) + direction * (net.minecraft.client.Minecraft.getInstance().hasShiftDown() ? 1 : STEP));
        onDone.run();
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) { take(event.x()); }

    @Override
    protected void onDrag(MouseButtonEvent event, double dragX, double dragY) { take(event.x()); }

    @Override
    public void onRelease(MouseButtonEvent event) { onDone.run(); }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (button == 1 && active && visible && isMouseOver(mouseX, mouseY)) {
            set(0);
            onDone.run();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!isMouseOver(mouseX, mouseY) || scrollY == 0) return false;
        step(scrollY > 0 ? 1 : -1);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        if (keyCode != GLFW.GLFW_KEY_LEFT && keyCode != GLFW.GLFW_KEY_RIGHT) return false;
        step(keyCode == GLFW.GLFW_KEY_RIGHT ? 1 : -1);
        return true;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        var font = Minecraft.getInstance().font;
        int left = getX();
        int top = getY();
        int bottom = top + height;
        double now = value.getAsDouble();
        int middle = left + width / 2;
        double share = Math.max(-1, Math.min(1, now / limit));
        int knob = (int) Math.round(left + (width - KNOB_W) * (share + 1) / 2);
        graphics.fill(left, top, left + width, bottom, UiTheme.FIELD_BG);
        graphics.fill(Math.min(middle, knob + KNOB_W / 2), top + 1, Math.max(middle, knob + KNOB_W / 2), bottom - 1,
                UiTheme.CONTROL_CHOSEN);
        graphics.fill(middle, top + 1, middle + 1, bottom - 1, UiTheme.BORDER);
        graphics.fill(knob, top, knob + KNOB_W, bottom, UiTheme.ACCENT);
        graphics.outline(left, top, width, height, isHoveredOrFocused() ? UiTheme.ACCENT : UiTheme.CONTROL_BORDER);
        int textTop = top + (height - font.lineHeight) / 2 + 1;
        graphics.text(font, getMessage(), left + UiTheme.PAD_S, textTop, UiTheme.TEXT);
        String number = Math.round(now) + unit;
        graphics.text(font, number, left + width - UiTheme.PAD_S - font.width(number), textTop, UiTheme.TEXT);
    }

    @Override
    public void playDownSound(net.minecraft.client.sounds.SoundManager sounds) {}

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
}
