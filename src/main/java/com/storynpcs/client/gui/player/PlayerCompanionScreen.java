package com.storynpcs.client.gui.player;

import com.storynpcs.client.ui.UiCompat;
import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.widgets.SelectableList;
import com.storynpcs.client.ui.widgets.SelectionModel;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.domain.panel.PlayerPanels.CompanionRow;
import com.storynpcs.domain.panel.PlayerPanels.CompanionView;
import com.storynpcs.network.ServerboundPanelActionPayload;
import com.storynpcs.service.PlayerPanelViews;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import com.storynpcs.compat.net.PacketDistributor;

import java.util.List;
import java.util.UUID;

/**
 * The player's hired companions: who they are, how they are doing, what they
 * cost, and the orders that can be given (follow, stay, guard, dismiss).
 * The server checks ownership and sends the refreshed view back.
 */
public class PlayerCompanionScreen extends UiScreen {

    private static final int ROW_H = 24;
    private static final String KEY = "gui.storynpcs.companions.";

    private final CompanionView view;
    private final UUID sessionId;
    private final SelectionModel<String> selection = new SelectionModel<>();
    private final ScrollState scroll = new ScrollState();
    private SelectableList<CompanionRow, String> list;
    /** Companion whose Dismiss button was pressed once. */
    private String dismissArmedFor;

    public PlayerCompanionScreen(CompanionView view, UUID sessionId) {
        super(Component.translatable(KEY + "title"));
        this.view = view;
        this.sessionId = sessionId != null ? sessionId : new UUID(0L, 0L);
    }

    private List<CompanionRow> rows() {
        return view.companions() == null ? List.of() : view.companions();
    }

    @Override
    protected void initContent() {
        setStatus(Component.translatable(KEY + "count", rows().size()));
        list = new SelectableList<>(
                contentLeft(), contentTop(), contentWidth(),
                contentBottom() - contentTop(), ROW_H,
                CompanionRow::entityUuid, PlayerCompanionScreen::label,
                selection, scroll);
        list.setDetailRenderer(PlayerCompanionScreen::detail);
        list.setOnSelect(row -> resetDismiss());
        list.setRows(rows());
        if (selection.selected() == null && !rows().isEmpty()
                && !selection.select(view.focusUuid())) {
            selection.select(rows().get(0).entityUuid());
        }
        addRenderableWidget(list);
        if (!rows().isEmpty()) {
            addFooterAction(Component.translatable(KEY + "follow"),
                    b -> order(ServerboundPanelActionPayload.ACTION_FOLLOW));
            addFooterAction(Component.translatable(KEY + "stay"),
                    b -> order(ServerboundPanelActionPayload.ACTION_STAY));
            addFooterAction(Component.translatable(KEY + "guard"),
                    b -> order(ServerboundPanelActionPayload.ACTION_GUARD));
            addFooterAction(Component.translatable(KEY + "dismiss"), this::dismiss);
        }
        addFooterAction(Component.translatable("gui.storynpcs.close"), b -> onClose());
    }

    private void order(String action) {
        CompanionRow row = list.selectedRow();
        if (row == null) {
            echo(Component.translatable(KEY + "select"), 3000);
            return;
        }
        PacketDistributor.sendToServer(new ServerboundPanelActionPayload(
                sessionId, PlayerPanelViews.PANEL_COMPANIONS, action, row.entityUuid()));
    }

    /** Dismissing loses the companion, so it takes a second click. */
    private void dismiss(Button button) {
        CompanionRow row = list.selectedRow();
        if (row != null && !row.entityUuid().equals(dismissArmedFor)) {
            dismissArmedFor = row.entityUuid();
            echo(Component.translatable(KEY + "dismiss_confirm"), 4000);
            return;
        }
        dismissArmedFor = null;
        order(ServerboundPanelActionPayload.ACTION_DISMISS);
    }

    private void resetDismiss() {
        dismissArmedFor = null;
    }

    @Override
    protected void onStatusExpired() {
        resetDismiss();
    }

    private static Component label(CompanionRow row) {
        String state = row.paused() ? "paused"
                : String.valueOf(row.state()).toLowerCase(java.util.Locale.ROOT);
        return Component.translatable(KEY + "row", row.name(),
                Component.translatable(KEY + "state." + state)
                        .withStyle(UiCompat.color(row.paused() ? UiTheme.WARNING : UiTheme.SUCCESS)),
                (int) Math.ceil(row.health()), (int) row.maxHealth());
    }

    private static Component detail(CompanionRow row) {
        Component wage = WageText.of(row.wageItem(), row.wageAmount(), row.wageIntervalTicks());
        String stage = row.stageId() == null ? "" : row.stageId();
        return stage.isEmpty()
                ? Component.translatable(KEY + "detail", wage, row.talentCount())
                : Component.translatable(KEY + "detail_stage", wage, row.talentCount(),
                        stage.substring(stage.indexOf(':') + 1).replace('_', ' '));
    }

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (rows().isEmpty()) {
            renderEmpty(graphics, Component.translatable(KEY + "empty"));
        }
    }
}
