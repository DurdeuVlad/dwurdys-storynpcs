package com.storynpcs.client.gui.player;

import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.client.ui.widgets.SelectableList;
import com.storynpcs.client.ui.widgets.SelectionModel;
import com.storynpcs.domain.panel.PlayerPanels.LessonRow;
import com.storynpcs.domain.panel.PlayerPanels.TrainerView;
import com.storynpcs.network.ComponentJson;
import com.storynpcs.network.ServerboundPanelActionPayload;
import com.storynpcs.service.PlayerPanelViews;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.util.UUID;

/** The lessons of a trainer, each with its price or the reason why the player can't have it now. */
public class PlayerTrainerScreen extends UiScreen {

    private static final int ROW_H = 24;

    private final TrainerView view;
    private final UUID sessionId;
    private final String wanted;
    private final SelectionModel<String> selection = new SelectionModel<>();
    private final ScrollState scroll = new ScrollState();
    private SelectableList<LessonRow, String> list;
    private Button learn;

    /** @param before the screen that this one replaces: after a lesson, the choice stays */
    public PlayerTrainerScreen(TrainerView view, UUID sessionId, Screen before) {
        super(Component.translatable("gui.storynpcs.trainer.title", view.trainer()));
        this.view = view;
        this.sessionId = sessionId != null ? sessionId : new UUID(0L, 0L);
        this.wanted = before instanceof PlayerTrainerScreen trainer ? trainer.selection.selected() : null;
    }

    @Override
    protected Component headerNote() { return PriceText.coinsIfAny(); }

    @Override
    protected void initContent() {
        list = new SelectableList<>(contentLeft(), contentTop(), contentWidth(), contentBottom() - contentTop(), ROW_H,
                LessonRow::id, this::label, selection, scroll);
        list.setDetailRenderer(this::detail);
        list.setOnSelect(row -> chosen());
        list.setOnActivate(row -> learn());
        list.setRows(view.lessons());
        if (selection.selected() == null && !view.lessons().isEmpty() && !selection.select(wanted)) {
            selection.select(view.lessons().getFirst().id());
        }
        addRenderableWidget(list);
        addFooterAction(Component.translatable("gui.storynpcs.trainer.learn"), b -> learn());
        addFooterAction(Component.translatable("gui.storynpcs.close"), b -> onClose());
    }

    @Override
    protected void postInit() {
        learn = footerButtons().getFirst();
        if (!view.answer().isEmpty()) setStatus(text(view.answer()));
        chosen();
    }

    private void chosen() {
        LessonRow row = list.selectedRow();
        learn.active = row != null && row.locked().isEmpty();
    }

    private Component label(LessonRow row) {
        boolean locked = !row.locked().isEmpty();
        Component gives = text(row.gives());
        MutableComponent label = row.title().isBlank() ? gives.copy()
                : Component.literal(row.title()).append(Component.literal("  ").append(gives)
                        .withStyle(locked ? ChatFormatting.DARK_GRAY : ChatFormatting.GRAY));
        return locked ? label.withStyle(ChatFormatting.DARK_GRAY) : label;
    }

    private Component detail(LessonRow row) {
        if (!row.locked().isEmpty()) return text(row.locked()).copy().withStyle(ChatFormatting.RED);
        Component item = row.price() > 0 ? PriceText.of(row.priceItem(), row.price()) : null;
        Component levels = row.priceLevels() > 0
                ? Component.translatable("gui.storynpcs.trainer.levels", row.priceLevels()) : null;
        if (item == null && levels == null) return Component.translatable("gui.storynpcs.trainer.free");
        if (item == null) return levels;
        return levels == null ? item : item.copy().append(" + ").append(levels);
    }

    private Component text(String json) {
        Component text = ComponentJson.fromJson(json, minecraft.level.registryAccess());
        return text == null ? Component.empty() : text;
    }

    private void learn() {
        LessonRow row = list.selectedRow();
        if (row == null || !row.locked().isEmpty()) return;
        ClientPacketDistributor.sendToServer(new ServerboundPanelActionPayload(sessionId, PlayerPanelViews.PANEL_TRAINER,
                ServerboundPanelActionPayload.ACTION_LEARN, row.id()));
    }

    @Override
    protected void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (view.lessons().isEmpty()) {
            renderEmpty(graphics, Component.translatable("gui.storynpcs.trainer.empty"));
        }
    }
}
