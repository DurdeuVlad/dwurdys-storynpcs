package com.storynpcs.client.ui.widgets;

import com.storynpcs.client.ui.UiTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** One of several things to choose from, with a large picture above its name. */
public class ChoiceCard extends FlatButton {

    public static final int HEIGHT = 74;
    private static final int ICON = 32;
    private static final int LINES = 3;

    private final ItemStack icon;

    public ChoiceCard(Component text, ItemStack icon, int x, int y, int width, Runnable onPress) {
        super(FlatButton.builder(text, b -> onPress.run()).bounds(x, y, width, HEIGHT));
        this.icon = icon;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        renderPlate(graphics);
        var font = Minecraft.getInstance().font;
        graphics.pose().pushMatrix();
        graphics.pose().translate(getX() + (getWidth() - ICON) / 2.0F, getY() + UiTheme.PAD_XS);
        graphics.pose().scale(2, 2);
        graphics.item(icon, 0, 0);
        graphics.pose().popMatrix();
        var lines = font.split(getMessage(), getWidth() - 2 * UiTheme.PAD_XS);
        for (int i = 0; i < Math.min(LINES, lines.size()); i++) {
            graphics.centeredText(font, lines.get(i), getX() + getWidth() / 2,
                    getY() + ICON + UiTheme.PAD_S + i * (font.lineHeight + 1), UiTheme.TEXT);
        }
    }
}
