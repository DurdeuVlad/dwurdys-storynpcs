package com.storynpcs.client.hud;

import net.minecraft.client.gui.Font;
import com.storynpcs.network.ClientboundQuestToastPayload.Kind;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Locale;

/** "New quest", "Quest completed" and "Quest failed" pop-ups in the style of advancements. */
public final class QuestToast implements Toast {

    private static final Identifier BACKGROUND =
            Identifier.withDefaultNamespace("toast/advancement");
    private static final long DISPLAY_MILLIS = 5000L;
    private static final int TEXT_W = 125;

    private final Kind kind;
    private final Component title;
    private final ItemStack icon;
    private Visibility wanted = Visibility.SHOW;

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
        g.text(font, Component.translatable("quest.storynpcs.toast." + kind.name().toLowerCase(Locale.ROOT)),
                30, 7, switch (kind) {
                    case STARTED -> 0xFFFFFF00;
                    case COMPLETED -> 0xFFFF88FF;
                    case FAILED -> 0xFFFF7070;
                }, false);
        String name = title.getString();
        if (font.width(name) > TEXT_W) {
            name = font.plainSubstrByWidth(name, TEXT_W - font.width("...")) + "...";
        }
        g.text(font, name, 30, 18, 0xFFFFFFFF, false);
        g.fakeItem(icon, 8, 8);
    }
}
