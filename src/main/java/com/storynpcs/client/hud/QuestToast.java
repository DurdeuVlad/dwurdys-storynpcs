package com.storynpcs.client.hud;

import com.storynpcs.network.ClientboundQuestToastPayload.Kind;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Locale;

/** "New quest", "Quest completed" and "Quest failed" pop-ups in the style of advancements. */
public final class QuestToast implements Toast {

    private static final ResourceLocation BACKGROUND =
            ResourceLocation.withDefaultNamespace("toast/advancement");
    private static final long DISPLAY_MILLIS = 5000L;
    private static final int TEXT_W = 125;

    private final Kind kind;
    private final Component title;
    private final ItemStack icon;

    public QuestToast(Kind kind, Component title) {
        this.kind = kind;
        this.title = title;
        this.icon = new ItemStack(switch (kind) {
            case STARTED -> Items.WRITABLE_BOOK;
            case COMPLETED -> Items.EMERALD;
            case FAILED -> Items.CLOCK;
        });
    }

    @Override
    public Visibility render(GuiGraphics g, ToastComponent toasts, long visibleFor) {
        var font = toasts.getMinecraft().font;
        g.blitSprite(BACKGROUND, 0, 0, width(), height());
        g.drawString(font, Component.translatable("quest.storynpcs.toast." + kind.name().toLowerCase(Locale.ROOT)),
                30, 7, switch (kind) {
                    case STARTED -> 0xFFFFFF00;
                    case COMPLETED -> 0xFFFF88FF;
                    case FAILED -> 0xFFFF7070;
                }, false);
        String name = title.getString();
        if (font.width(name) > TEXT_W) {
            name = font.plainSubstrByWidth(name, TEXT_W - font.width("...")) + "...";
        }
        g.drawString(font, name, 30, 18, 0xFFFFFFFF, false);
        g.renderFakeItem(icon, 8, 8);
        return visibleFor >= DISPLAY_MILLIS * toasts.getNotificationDisplayTimeMultiplier()
                ? Visibility.HIDE : Visibility.SHOW;
    }
}
