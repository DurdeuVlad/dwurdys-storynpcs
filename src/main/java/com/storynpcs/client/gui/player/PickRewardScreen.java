package com.storynpcs.client.gui.player;

import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.ChoiceCard;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.network.ClientboundRewardChoicePayload;
import com.storynpcs.network.ServerboundPickRewardPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** The rewards of which a player can pick one. Closed without picking, the choice waits. */
public class PickRewardScreen extends UiScreen {

    private static final int MIN_CARD_W = 84;
    private static final int TEXT_H = 14;

    private final ClientboundRewardChoicePayload choice;
    private final List<ChoiceCard> cards = new ArrayList<>();
    private final ScrollState scroll = new ScrollState();
    private int picked = -1;
    private boolean sent;

    public PickRewardScreen(ClientboundRewardChoicePayload choice) {
        super(choice.from().isBlank() ? Component.translatable("gui.storynpcs.pick_reward.title")
                : Component.translatable("gui.storynpcs.pick_reward.title_from", choice.from()));
        this.choice = choice;
    }

    private int perRow() {
        return Math.min(choice.options().size(), (contentWidth() + UiTheme.PAD_S) / (MIN_CARD_W + UiTheme.PAD_S));
    }

    @Override
    protected int contentHeight() {
        int rows = (choice.options().size() + perRow() - 1) / perRow();
        return TEXT_H + rows * (ChoiceCard.HEIGHT + UiTheme.PAD_S);
    }

    @Override
    protected void initContent() {
        cards.clear();
        int count = choice.options().size();
        int perRow = perRow();
        int width = (contentWidth() - UiTheme.PAD_S * (perRow - 1)) / perRow;
        int top = contentTop() + TEXT_H;
        int rowH = ChoiceCard.HEIGHT + UiTheme.PAD_S;
        int rows = Math.max(1, (contentBottom() - top + UiTheme.PAD_S) / rowH);
        scroll.setViewportSize(rows);
        scroll.setContentSize((count + perRow - 1) / perRow);
        for (int i = scroll.offset() * perRow; i < Math.min(count, (scroll.offset() + rows) * perRow); i++) {
            int at = i;
            var option = choice.options().get(i);
            ChoiceCard card = new ChoiceCard(option.text(), option.icon(),
                    contentLeft() + i % perRow * (width + UiTheme.PAD_S),
                    top + (i / perRow - scroll.offset()) * rowH, width, () -> pick(at));
            card.chosen(i == picked);
            cards.add(card);
            addRenderableWidget(card);
        }
        addFooterAction(Component.translatable("gui.storynpcs.pick_reward.take"), b -> take());
        addFooterAction(Component.translatable("gui.storynpcs.pick_reward.later"), b -> onClose());
        if (choice.more() > 0) setStatus(Component.translatable("gui.storynpcs.pick_reward.more", choice.more()));
    }

    @Override
    protected void postInit() {
        Button take = footerButtons().getFirst();
        take.active = picked >= 0 && !sent;
    }

    private void pick(int index) {
        picked = index;
        rebuildWidgets();
    }

    private void take() {
        if (picked < 0 || sent) return;
        sent = true;
        PacketDistributor.sendToServer(new ServerboundPickRewardPayload(choice.id(), picked));
        onClose();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!scroll.wheel(scrollY)) return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        rebuildWidgets();
        return true;
    }

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.drawCenteredString(font, Component.translatable("gui.storynpcs.pick_reward.hint"),
                panelX + panelW / 2, contentTop() + 1, UiTheme.TEXT_MUTED);
        for (int i = 0; i < cards.size(); i++) {
            var option = choice.options().get(scroll.offset() * perRow() + i);
            if (cards.get(i).isMouseOver(mouseX, mouseY) && option.isItem() && !option.icon().isEmpty()) {
                setTooltipForNextRenderPass(getTooltipFromItem(minecraft, option.icon()).stream()
                        .map(Component::getVisualOrderText).toList());
            }
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
