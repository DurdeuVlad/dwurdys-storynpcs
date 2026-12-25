package com.storynpcs.client.hud;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** "New quest" and "Quest completed" pop-ups in the style of advancements. */
public final class QuestToast implements Toast {

    private static final Identifier BACKGROUND =
            Identifier.withDefaultNamespace("toast/advancement");
    private static final long DISPLAY_MILLIS = 5000L;
    private static final int TEXT_W = 125;

    private final boolean completed;
    private final Component title;
    private final ItemStack icon;
    private Visibility wanted = Visibility.SHOW;

    public QuestToast(boolean completed, Component title) {
        this.completed = completed;
        this.title = title;
        this.icon = new ItemStack(completed ? Items.EMERALD : Items.WRITABLE_BOOK);
    }

    @Override
    public Visibility getWantedVisibility() {
        return wanted;
    }

    @Override
    public void update(ToastManager toasts, long visibleFor) {
        wanted = visibleFor >= DISPLAY_MILLIS * toasts.getNotificationDisplayTimeMultiplier()
                ? Visibility.HIDE : Visibility.SHOW;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, Font font, long visibleFor) {
        g.blitSprite(RenderPipelines.GUI_TEXTURED, BACKGROUND, 0, 0, width(), height());
        g.text(font, Component.translatable(completed
                ? "quest.storynpcs.toast.completed" : "quest.storynpcs.toast.started"),
                30, 7, completed ? 0xFFFF88FF : 0xFFFFFF00, false);
        String name = title.getString();
        if (font.width(name) > TEXT_W) {
            name = font.plainSubstrByWidth(name, TEXT_W - font.width("...")) + "...";
        }
        g.text(font, name, 30, 18, 0xFFFFFFFF, false);
        g.fakeItem(icon, 8, 8);
    }
}
