package com.storynpcs.client.ui.widgets;

import com.storynpcs.client.ui.UiTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * The button of the StoryNPCs screens: a flat plate in {@link UiTheme} colors.
 * Built like a vanilla {@link Button}, and usable wherever one is expected.
 */
public class FlatButton extends Button {

    private boolean chosen;
    private boolean leftAligned;
    private Runnable onRightClick;

    protected FlatButton(Button.Builder builder) {
        super(builder);
    }

    public static Button.Builder builder(Component label, OnPress onPress) {
        return new Button.Builder(label, onPress) {
            @Override
            public Button build() { return build(FlatButton::new); }
        };
    }

    public static FlatButton of(Component label, int x, int y, int width, Runnable onPress) {
        return (FlatButton) builder(label, b -> onPress.run()).bounds(x, y, width, UiTheme.BUTTON_H).build();
    }

    /** Marks the option that is in effect, such as the open section. */
    public FlatButton chosen(boolean chosen) {
        this.chosen = chosen;
        return this;
    }

    public FlatButton leftAligned() {
        this.leftAligned = true;
        return this;
    }

    /** Runs on a right click instead of the normal press, such as stepping backwards. */
    public FlatButton onRightClick(Runnable action) {
        this.onRightClick = action;
        return this;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (button == 1 && onRightClick != null && active && visible && isMouseOver(mouseX, mouseY)) {
            playDownSound(Minecraft.getInstance().getSoundManager());
            onRightClick.run();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    protected final void renderPlate(GuiGraphicsExtractor graphics) {
        boolean lit = active && isHoveredOrFocused();
        graphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), chosen ? UiTheme.CONTROL_CHOSEN
                : lit ? UiTheme.CONTROL_HOVER : UiTheme.SURFACE_RAISED);
        graphics.outline(getX(), getY(), getWidth(), getHeight(),
                chosen || lit ? UiTheme.ACCENT : UiTheme.CONTROL_BORDER);
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        renderPlate(graphics);
        int left = getX();
        int top = getY();
        int color = active || chosen ? UiTheme.TEXT : UiTheme.TEXT_DISABLED;
        var font = Minecraft.getInstance().font;
        int textTop = top + (getHeight() - font.lineHeight) / 2 + 1;
        // The plain message: getMessage() greys it out by itself when the button is inactive.
        if (leftAligned && font.width(this.message) <= getWidth() - 2 * UiTheme.PAD_S) {
            graphics.text(font, this.message, left + UiTheme.PAD_S, textTop, color);
        } else {
            Component label = this.message.copy().withStyle(style -> style.getColor() == null
                    ? style.withColor(color & 0xFFFFFF) : style);
            extractScrollingStringOverContents(
                    graphics.textRendererForWidget(this, GuiGraphicsExtractor.HoveredTextEffects.NONE),
                    label, UiTheme.PAD_XS);
        }
    }
}
