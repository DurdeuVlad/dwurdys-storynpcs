package com.storynpcs.client.gui;

import net.minecraft.client.input.MouseButtonEvent;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.editor.skin.SkinPart;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

import java.util.EnumSet;
import java.util.Set;

/** A small figure; clicking a part hides it, to reach what is behind it. */
final class BodyPartSwitch extends AbstractWidget {

    static final int WIDTH = 26;
    static final int HEIGHT = 50;

    private final EnumSet<SkinPart> shown = EnumSet.allOf(SkinPart.class);

    BodyPartSwitch() {
        super(0, 0, WIDTH, HEIGHT, Component.translatable("gui.storynpcs.skin.parts"));
    }

    Set<SkinPart> shown() { return shown; }

    /** As seen from the front: x, y, width and height. */
    private static int[] place(SkinPart part) {
        return switch (part) {
            case HEAD -> new int[] {7, 0, 12, 12};
            case BODY -> new int[] {7, 13, 12, 18};
            case RIGHT_ARM -> new int[] {0, 13, 6, 18};
            case LEFT_ARM -> new int[] {20, 13, 6, 18};
            case RIGHT_LEG -> new int[] {6, 32, 6, 18};
            case LEFT_LEG -> new int[] {13, 32, 6, 18};
        };
    }

    private SkinPart at(double mouseX, double mouseY) {
        for (SkinPart part : SkinPart.values()) {
            int[] p = place(part);
            double x = mouseX - getX() - p[0];
            double y = mouseY - getY() - p[1];
            if (x >= 0 && x < p[2] + 1 && y >= 0 && y < p[3] + 1) return part;
        }
        return null;
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        SkinPart part = at(mouseX, mouseY);
        if (part == null) return;
        if (!shown.remove(part)) shown.add(part);
        // With the last part gone there is nothing left to paint on.
        if (shown.isEmpty()) shown.addAll(EnumSet.allOf(SkinPart.class));
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        SkinPart over = isMouseOver(mouseX, mouseY) ? at(mouseX, mouseY) : null;
        for (SkinPart part : SkinPart.values()) {
            int[] p = place(part);
            int x = getX() + p[0];
            int y = getY() + p[1];
            boolean on = shown.contains(part);
            graphics.fill(x, y, x + p[2], y + p[3], on ? UiTheme.CONTROL_CHOSEN : UiTheme.FIELD_BG);
            graphics.outline(x, y, p[2], p[3],
                    part == over ? UiTheme.TEXT : on ? UiTheme.ACCENT : UiTheme.CONTROL_BORDER);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
}
