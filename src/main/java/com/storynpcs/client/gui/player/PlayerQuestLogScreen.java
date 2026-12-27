package com.storynpcs.client.gui.player;

import com.storynpcs.client.hud.GuideView;
import com.storynpcs.client.hud.QuestTrackerLayer;
import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.FlatButton;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.client.ui.widgets.SelectableList;
import com.storynpcs.client.ui.widgets.SelectionModel;
import com.storynpcs.domain.panel.PlayerPanels.QuestLogView;
import com.storynpcs.domain.panel.PlayerPanels.TitleRow;
import com.storynpcs.domain.quest.GuideSpot;
import com.storynpcs.network.ServerboundPanelActionPayload;
import com.storynpcs.runtime.quest.QuestHudState;
import com.storynpcs.service.PlayerPanelViews;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The player's journal: their quests, and every quest, boss and place that is open to them now.
 * The server decides what is in it; the client only draws it and says how far away things are.
 */
public class PlayerQuestLogScreen extends UiScreen {

    private static final String KEY = "gui.storynpcs.quest_log.";
    private static final int LINE_H = 10;

    private QuestLogView view;
    private UUID sessionId;
    private JournalPage page = JournalPage.QUESTS;
    private SelectableList<JournalPage.Row, String> list;
    private Button wayButton;
    private final Map<JournalPage, SelectionModel<String>> selections = new EnumMap<>(JournalPage.class);
    private final Map<JournalPage, ScrollState> scrolls = new EnumMap<>(JournalPage.class);
    private final ScrollState detailScroll = new ScrollState();
    private String detailOf = "";

    public PlayerQuestLogScreen(QuestLogView view, UUID sessionId) {
        super(Component.translatable(KEY + "title"));
        for (JournalPage one : JournalPage.values()) {
            selections.put(one, new SelectionModel<>());
            scrolls.put(one, new ScrollState());
        }
        updateFields(view, sessionId);
    }

    private void updateFields(QuestLogView view, UUID sessionId) {
        this.view = view;
        this.sessionId = sessionId != null ? sessionId : new UUID(0L, 0L);
    }

    /** News from the server; the open page and the selected row stay. */
    public void updateView(QuestLogView view, UUID sessionId) {
        updateFields(view, sessionId);
        rebuildWidgets();
    }

    private int listTop() { return contentTop() + UiTheme.BUTTON_H + UiTheme.PAD_S; }

    private int listHeight() {
        return Math.max(UiTheme.ROW_H * 4, (contentBottom() - listTop()) / 2 / UiTheme.ROW_H * UiTheme.ROW_H);
    }

    private int detailTop() { return listTop() + listHeight() + UiTheme.PAD_M; }

    @Override
    protected void initContent() {
        List<JournalPage> pages = JournalPage.of(view);
        if (!pages.contains(page)) page = JournalPage.QUESTS;
        int tabW = (contentWidth() - UiTheme.PAD_S * (pages.size() - 1)) / pages.size();
        for (int i = 0; i < pages.size(); i++) {
            JournalPage one = pages.get(i);
            addRenderableWidget(FlatButton.of(
                    Component.translatable(KEY + "page." + one.key(), one.count(view)),
                    contentLeft() + i * (tabW + UiTheme.PAD_S), contentTop(), tabW, () -> {
                        page = one;
                        rebuildWidgets();
                    }).chosen(one == page));
        }
        SelectionModel<String> selection = selections.get(page);
        list = new SelectableList<>(contentLeft(), listTop(), contentWidth(), listHeight(),
                UiTheme.ROW_H, JournalPage.Row::key, this::label, selection, scrolls.get(page));
        var rows = page.rows(view);
        list.setRows(rows);
        if (selection.selected() == null) {
            rows.stream().filter(row -> row.key() != null).findFirst().ifPresent(row -> selection.select(row.key()));
        }
        list.setOnSelect(row -> selectionChanged());
        list.setOnActivate(row -> act());
        addRenderableWidget(list);
        addFooterAction(Component.translatable(KEY + "show_way"), b -> act());
        addFooterAction(Component.translatable("gui.storynpcs.close"), b -> onClose());
    }

    @Override
    protected void postInit() {
        wayButton = footerButtons().getFirst();
        selectionChanged();
    }

    private void selectionChanged() {
        JournalPage.Row row = list.selectedRow();
        if (page == JournalPage.TITLES) {
            TitleRow title = selectedTitle();
            wayButton.active = title != null && title.earned();
            wayButton.setMessage(Component.translatable(KEY + (title != null && title.worn() ? "take_off" : "wear")));
            return;
        }
        wayButton.active = row != null && row.canFollow();
        wayButton.setMessage(Component.translatable(KEY
                + (row != null && isFollowed(row) ? "stop" : row != null && row.where() == null ? "on_top" : "show_way")));
    }

    private boolean isFollowed(JournalPage.Row row) {
        return row.key() != null && row.key().equals(view.following());
    }

    private TitleRow selectedTitle() {
        JournalPage.Row row = list.selectedRow();
        return row == null ? null
                : view.titles().stream().filter(title -> title.titleId().equals(row.key())).findFirst().orElse(null);
    }

    /** What the first button does. */
    private void act() {
        if (page != JournalPage.TITLES) {
            showTheWay();
            return;
        }
        TitleRow title = selectedTitle();
        if (title == null || !title.earned()) return;
        PacketDistributor.sendToServer(new ServerboundPanelActionPayload(sessionId, PlayerPanelViews.PANEL_QUEST_LOG,
                ServerboundPanelActionPayload.ACTION_WEAR, title.worn() ? "" : title.titleId()));
    }

    /** Leads the player to the selected row and gets out of their way, or stops leading them there. */
    private void showTheWay() {
        JournalPage.Row row = list.selectedRow();
        if (row == null || !row.canFollow()) return;
        boolean stop = isFollowed(row);
        PacketDistributor.sendToServer(new ServerboundPanelActionPayload(sessionId,
                PlayerPanelViews.PANEL_QUEST_LOG, ServerboundPanelActionPayload.ACTION_LEAD, stop ? "" : row.key()));
        if (!stop) onClose();
    }

    private GuideView eyes() { return GuideView.of(this.minecraft.player, 1.0F); }

    private Component label(JournalPage.Row row) {
        if (row.key() == null) return Component.translatable(KEY + "group." + row.title()).withColor(UiTheme.TEXT_MUTED);
        var text = Component.literal(isFollowed(row) ? "\u27a4 " : "").withColor(GuideView.COLOR)
                .append(Component.literal(row.title()).withColor(row.color()));
        if (row.note() != null) {
            text.append("  ").append(Component.translatable(KEY + "note." + row.note()).withColor(UiTheme.TEXT_MUTED));
        }
        if (row.when() != null) text.append("  ").append(parse(row.when()).copy().withColor(UiTheme.TEXT_MUTED));
        if (row.where() != null) {
            text.append("  ").append(eyes().text(row.where()).copy().withColor(UiTheme.TEXT_MUTED));
        }
        return text;
    }

    private Component parse(String json) {
        try {
            var parsed = Component.Serializer.fromJson(json, this.minecraft.level.registryAccess());
            return parsed != null ? parsed : Component.empty();
        } catch (RuntimeException malformed) {
            return Component.literal(json);
        }
    }

    // ---- the selected row ----

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int top = detailTop();
        graphics.fill(contentLeft(), top - UiTheme.PAD_S, contentRight(), top - UiTheme.PAD_S + 1, UiTheme.BORDER);
        JournalPage.Row row = list.selectedRow();
        if (row == null) {
            String text = page == JournalPage.QUESTS && view.quests().isEmpty() && view.offers().isEmpty() ? "empty.quests" : "select";
            drawWrapped(graphics, Component.translatable(KEY + text), top, 0, UiTheme.TEXT_MUTED);
            return;
        }
        if (!row.key().equals(detailOf)) {
            detailOf = row.key();
            detailScroll.scrollTo(0);
        }
        graphics.enableScissor(contentLeft(), top, contentRight(), contentBottom());
        int start = top - detailScroll.offset() * LINE_H;
        int end = drawDetails(graphics, row, start);
        graphics.disableScissor();
        detailScroll.setViewportSize((contentBottom() - top) / LINE_H);
        detailScroll.setContentSize((end - start + LINE_H - 1) / LINE_H);
        if (detailScroll.scrollable()) {
            int track = contentBottom() - top;
            int thumb = Math.max(8, track * detailScroll.viewportSize() / detailScroll.contentSize());
            int at = top + (track - thumb) * detailScroll.offset()
                    / Math.max(1, detailScroll.contentSize() - detailScroll.viewportSize());
            graphics.fill(contentRight() - 2, at, contentRight(), at + thumb, UiTheme.ACCENT);
        }
    }

    private int drawDetails(GuiGraphics graphics, JournalPage.Row row, int y) {
        if (row.where() != null) {
            GuideView eyes = eyes();
            boolean arrow = eyes.hasArrow(row.where());
            if (arrow) eyes.drawArrow(graphics, row.where(), contentLeft(), y);
            Component way = row.giver() == null ? eyes.text(row.where())
                    : Component.translatable(KEY + "from", row.giver(), eyes.text(row.where()));
            y = drawWrapped(graphics, way, y, arrow ? GuideView.ARROW_SPACE : 0, GuideView.COLOR) + UiTheme.PAD_S;
        }
        if (row.about() != null) {
            y = drawWrapped(graphics, row.about(), y, 0, UiTheme.TEXT_MUTED);
        }
        if (row.details() == null) return y;
        String description = row.details().description();
        y = drawWrapped(graphics, Component.literal(description), y, 0, UiTheme.TEXT_MUTED);
        if (!description.isBlank()) y += UiTheme.PAD_S;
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
        return y;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseY >= detailTop() && mouseY < contentBottom() && detailScroll.wheel(scrollY)) return true;
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private int drawWrapped(GuiGraphics graphics, Component text, int y, int indent, int color) {
        if (text.getString().isBlank()) return y;
        for (var part : this.font.split(text, contentWidth() - indent - UiTheme.PAD_S)) {
            graphics.drawString(this.font, part, contentLeft() + indent, y, color);
            y += LINE_H;
        }
        return y;
    }
}
