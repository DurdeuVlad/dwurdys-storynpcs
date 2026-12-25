package com.storynpcs.client.gui.player;

import com.storynpcs.client.hud.QuestTrackerLayer;
import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.SelectableList;
import com.storynpcs.client.ui.widgets.SelectionModel;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.domain.panel.PlayerPanels.QuestLogView;
import com.storynpcs.domain.panel.PlayerPanels.QuestRow;
import com.storynpcs.runtime.quest.QuestHudState;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.UUID;

/**
 * The player's quests: what to do, how far along it is, and what it pays.
 * The server builds every line; the client only draws them.
 */
public class PlayerQuestLogScreen extends UiScreen {

    private static final String KEY = "gui.storynpcs.quest_log.";
    private static final int LINE_H = 10;

    private final QuestLogView view;
    private final UUID sessionId;
    private SelectableList<QuestRow, String> list;
    private final SelectionModel<String> selection = new SelectionModel<>();
    private final ScrollState scroll = new ScrollState();

    public PlayerQuestLogScreen(QuestLogView view, UUID sessionId) {
        super(Component.translatable(KEY + "title"));
        this.view = view;
        this.sessionId = sessionId != null ? sessionId : new UUID(0L, 0L);
    }

    private List<QuestRow> rows() {
        // Active quests first: they are what the player came to look up.
        return view.quests() == null ? List.of() : view.quests().stream()
                .sorted(java.util.Comparator.comparing(r -> !"IN_PROGRESS".equals(r.status())))
                .toList();
    }

    private int listHeight() {
        return Math.max(UiTheme.ROW_H * 3, (contentBottom() - contentTop()) * 2 / 5);
    }

    @Override
    protected void initContent() {
        setStatus(Component.translatable(KEY + "count", rows().size()));
        list = new SelectableList<>(
                contentLeft(), contentTop(), contentWidth(), listHeight(),
                UiTheme.ROW_H, QuestRow::questId, PlayerQuestLogScreen::label,
                selection, scroll);
        list.setRows(rows());
        if (selection.selected() == null && !rows().isEmpty()) {
            selection.select(rows().getFirst().questId());
        }
        addRenderableWidget(list);
        addFooterAction(Component.translatable("gui.storynpcs.close"), b -> onClose());
    }

    private static Component label(QuestRow row) {
        int color = switch (String.valueOf(row.status())) {
            case "COMPLETED" -> UiTheme.SUCCESS;
            case "FAILED" -> UiTheme.DANGER;
            default -> UiTheme.WARNING;
        };
        String status = row.pendingCompletion() ? "pending"
                : String.valueOf(row.status()).toLowerCase(java.util.Locale.ROOT);
        return Component.literal(row.title()).withColor(color)
                .append(Component.literal("  "))
                .append(Component.translatable(KEY + "status." + status).withColor(UiTheme.TEXT_MUTED));
    }

    private Component parse(String json) {
        try {
            var parsed = com.storynpcs.network.ComponentJson.fromJson(json, this.minecraft.level.registryAccess());
            return parsed != null ? parsed : Component.empty();
        } catch (RuntimeException malformed) {
            return Component.literal(json);
        }
    }

    @Override
    protected void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (rows().isEmpty()) {
            renderEmpty(graphics, Component.translatable(KEY + "empty"));
            return;
        }
        int top = contentTop() + listHeight() + UiTheme.PAD_M;
        graphics.fill(contentLeft(), top - UiTheme.PAD_S, contentRight(), top - UiTheme.PAD_S + 1, UiTheme.BORDER);
        QuestRow row = list != null ? list.selectedRow() : null;
        if (row == null || row.details() == null) {
            graphics.text(this.font, Component.translatable(KEY + "select"),
                    contentLeft(), top, UiTheme.TEXT_MUTED);
            return;
        }
        graphics.enableScissor(contentLeft(), top, contentRight(), contentBottom());
        int y = drawWrapped(graphics, Component.literal(row.details().description()), top, 0, UiTheme.TEXT_MUTED);
        if (y > top) y += UiTheme.PAD_S;
        for (var line : row.details().lines()) {
            var shown = QuestTrackerLayer.lineText(new QuestHudState.Line(
                    parse(line.text()), line.current(), line.required()));
            boolean done = line.current() >= line.required();
            y = drawWrapped(graphics, Component.literal(done ? "\u2714 " : "\u2022 ").append(shown), y, 4,
                    done ? UiTheme.SUCCESS : UiTheme.TEXT);
        }
        if (!row.details().rewards().isEmpty()) {
            y = drawWrapped(graphics, Component.translatable(KEY + "rewards"), y + UiTheme.PAD_S, 0, UiTheme.TEXT_MUTED);
            for (String reward : row.details().rewards()) {
                y = drawWrapped(graphics, parse(reward), y, 4, UiTheme.TEXT);
            }
        }
        graphics.disableScissor();
    }

    private int drawWrapped(GuiGraphicsExtractor graphics, Component text, int y, int indent, int color) {
        if (text.getString().isBlank()) return y;
        for (var part : this.font.split(text, contentWidth() - indent)) {
            graphics.text(this.font, part, contentLeft() + indent, y, color);
            y += LINE_H;
        }
        return y;
    }
}
