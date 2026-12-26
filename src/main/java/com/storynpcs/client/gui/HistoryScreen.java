package com.storynpcs.client.gui;

import com.storynpcs.client.ui.UiCompat;
import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.FlatButton;
import com.storynpcs.client.ui.widgets.ScrollRegion;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.client.ui.widgets.SelectableList;
import com.storynpcs.client.ui.widgets.SelectionModel;
import com.storynpcs.editor.world.WorldSection;
import com.storynpcs.history.TextChanges;
import com.storynpcs.network.ClientboundComparisonPayload;
import com.storynpcs.network.ClientboundHistoryPayload;
import com.storynpcs.network.ClientboundHistoryPayload.Row;
import com.storynpcs.network.ClientboundWorldResultPayload;
import com.storynpcs.network.ServerboundWorldPayload.Action;
import com.storynpcs.service.FileRestorer.Difference;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** The earlier versions of one file on the left, and what bringing one back would change on the right. */
public final class HistoryScreen extends UiScreen implements ChildScreen {

    private static final int LIST_W = 128;
    private static final int ENTRY_H = 22;
    private static final int MARK_W = 10;
    private static final int COMES_BG = 0x3022C55E;
    private static final int GOES_BG = 0x30EF4444;

    private final Screen parent;
    private final SelectionModel<Integer> selection = new SelectionModel<>();
    private final ScrollState scroll = new ScrollState();
    private ClientboundHistoryPayload history;
    /** Null until the server has answered. */
    private ClientboundComparisonPayload comparison;
    private SelectableList<Row, Integer> list;
    private ScrollRegion changes;
    private Button restore;

    /** @param mark plus, minus or nothing in front of a line of the file; null for our own words */
    private record Drawn(FormattedCharSequence text, String mark, int color, int background) {}
    private List<Drawn> drawn = List.of();

    public HistoryScreen(ClientboundHistoryPayload history, Screen parent) {
        super(titleOf(history));
        this.history = history;
        this.parent = parent;
        choose();
    }

    private static Component titleOf(ClientboundHistoryPayload history) {
        return Component.translatable("gui.storynpcs.world.history.title", history.name(), history.kind());
    }

    /** Restoring may have given the thing another name. */
    @Override public Component getTitle() { return titleOf(history); }

    @Override public Screen parent() { return parent; }
    @Override public void onClose() { minecraft.setScreen(parent); }

    public String file() { return history.file(); }

    /** The versions changed: one was restored. */
    public void update(ClientboundHistoryPayload history) {
        this.history = history;
        // Not the version that was just put away: a second click would bring the mistake back.
        select(history.versions().stream().filter(Row::isVersion).findFirst());
        rebuildWidgets();
    }

    /** The version before the one in use is what somebody who made a mistake is looking for. */
    private void choose() {
        List<Row> versions = history.versions();
        select(versions.stream().filter(Row::isVersion).filter(row -> row.number() != inUse()).findFirst()
                .or(() -> versions.stream().filter(Row::isVersion).findFirst()));
    }

    private void select(Optional<Row> version) {
        selection.setItems(history.versions().stream().map(Row::number).toList());
        version.ifPresent(row -> selection.select(row.number()));
    }

    /** The number of the version in use, or -1 while the file is deleted. */
    private int inUse() {
        return history.versions().isEmpty() || !history.versions().get(0).isVersion() ? -1
                : history.versions().get(0).number();
    }

    // ---- layout ----

    @Override
    protected void initContent() {
        list = new SelectableList<>(contentLeft(), contentTop(), LIST_W, contentBottom() - contentTop(), ENTRY_H,
                Row::number, this::when, selection, scroll);
        list.setDetailRenderer(Row::happened);
        list.setOnSelect(row -> compare());
        addRenderableWidget(list);
        int left = contentLeft() + LIST_W + UiTheme.PAD_M;
        changes = new ScrollRegion(left, contentTop(), contentRight() - left, contentBottom() - contentTop());
        changes.setContentRenderer(this::renderChanges);
        addRenderableWidget(changes);
        addFooterAction(Component.translatable("gui.storynpcs.world.history.restore"), b -> restore());
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.close"), b -> onClose());
        list.setRows(history.versions());
    }

    /** The button that {@link #compare} switches on and off exists only now. */
    @Override
    protected void postInit() {
        restore = footerButtons().get(0);
        compare();
    }

    private Component when(Row row) {
        String time = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                .withLocale(java.util.Locale.getDefault()).format(Instant.ofEpochMilli(row.at()).atZone(ZoneId.systemDefault()));
        return row.number() == inUse() ? Component.translatable("gui.storynpcs.world.history.now").withStyle(UiCompat.color(UiTheme.ACCENT))
                : Component.literal(time);
    }

    // ---- talking to the server ----

    private void compare() {
        comparison = null;
        Row row = list.selectedRow();
        if (row != null && row.isVersion()) {
            WorldScreen.send(Action.COMPARE, WorldSection.HISTORY, history.file(), String.valueOf(row.number()));
        }
        layOut();
    }

    public void show(ClientboundComparisonPayload answer) {
        Row row = list == null ? null : list.selectedRow();
        // Somebody may have clicked on by the time an answer comes.
        if (row == null || row.number() != answer.number() || !answer.file().equals(history.file())) return;
        comparison = answer;
        layOut();
        changes.scroll().scrollTo(0);
    }

    private void restore() {
        Row row = list.selectedRow();
        if (row == null || !restore.active) return;
        restore.active = false;
        WorldScreen.send(Action.RESTORE, WorldSection.HISTORY, history.file(), String.valueOf(row.number()));
    }

    public void onResult(ClientboundWorldResultPayload result) {
        echo(result.message().copy().withStyle(UiCompat.color(result.success() ? UiTheme.SUCCESS : UiTheme.DANGER)),
                result.success() ? 5000 : 10000);
        if (!result.success()) layOut();
    }

    // ---- what changes ----

    private void layOut() {
        restore.active = comparison != null && comparison.problem().isEmpty() && comparison.difference() != Difference.NONE;
        List<Drawn> lines = new ArrayList<>();
        Row row = list.selectedRow();
        if (row == null) {
            add(lines, text("none_selected"), UiTheme.TEXT_MUTED);
        } else if (!row.isVersion()) {
            add(lines, text("was_deleted"), UiTheme.TEXT_MUTED);
        } else if (comparison == null) {
            add(lines, Component.translatable("gui.storynpcs.world.loading"), UiTheme.TEXT_MUTED);
        } else {
            describe(lines);
        }
        drawn = lines;
        changes.setContentHeight(lines.size() * (font.lineHeight + 1));
    }

    private void describe(List<Drawn> lines) {
        if (!comparison.problem().isEmpty()) {
            add(lines, Component.translatable("gui.storynpcs.world.history.broken", comparison.problem()), UiTheme.DANGER);
            gap(lines);
        }
        switch (comparison.difference()) {
            case NONE -> add(lines, text(history.versions().size() == 1 ? "only_one" : "this_is_now"), UiTheme.TEXT_MUTED);
            case NOT_TEXT -> add(lines, text("not_text"), UiTheme.TEXT_MUTED);
            case ONLY_WRITTEN_DIFFERENTLY -> add(lines, text("same_meaning"), UiTheme.TEXT_MUTED);
            case LINES -> {
                if (comparison.problem().isEmpty()) {
                    add(lines, text(inUse() < 0 ? "comes_back" : "legend"), UiTheme.TEXT_MUTED);
                    gap(lines);
                }
                for (TextChanges.Line line : comparison.lines()) {
                    switch (line.kind()) {
                        case SAME -> addLine(lines, "", line.text(), UiTheme.TEXT_MUTED, 0);
                        case GOES -> addLine(lines, "-", line.text(), UiTheme.DANGER, GOES_BG);
                        case COMES -> addLine(lines, "+", line.text(), UiTheme.SUCCESS, COMES_BG);
                        case GAP -> addLine(lines, "", "...", UiTheme.TEXT_DISABLED, 0);
                        case MORE -> add(lines, text("more"), UiTheme.TEXT_MUTED);
                    }
                }
            }
        }
    }

    private static Component text(String key) { return Component.translatable("gui.storynpcs.world.history." + key); }

    private void gap(List<Drawn> lines) { lines.add(new Drawn(FormattedCharSequence.EMPTY, null, 0, 0)); }

    /** The width without the scroll bar, which comes and goes with the text. */
    private int textWidth() { return changes.getWidth() - UiTheme.PAD_M; }

    private void add(List<Drawn> lines, Component text, int color) {
        for (FormattedCharSequence part : font.split(text, textWidth())) lines.add(new Drawn(part, null, color, 0));
    }

    private void addLine(List<Drawn> lines, String mark, String text, int color, int background) {
        List<FormattedCharSequence> parts = font.split(Component.literal(text), textWidth() - MARK_W);
        for (int i = 0; i < parts.size(); i++) lines.add(new Drawn(parts.get(i), i == 0 ? mark : "", color, background));
    }

    private void renderChanges(GuiGraphics graphics, int left, int top, int right, int bottom) {
        int height = font.lineHeight + 1;
        for (int i = 0; i < drawn.size(); i++) {
            int y = top + i * height;
            if (y + height < changes.getY() || y > changes.getY() + changes.getHeight()) continue;
            Drawn line = drawn.get(i);
            if (line.background() != 0) graphics.fill(left, y, right, y + height, line.background());
            int x = left + 1;
            if (line.mark() != null) {
                graphics.drawString(font, line.mark(), x, y + 1, line.color(), false);
                x += MARK_W;
            }
            graphics.drawString(font, line.text(), x, y + 1, line.color(), false);
        }
    }

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int divider = contentLeft() + LIST_W + UiTheme.PAD_S;
        graphics.fill(divider, contentTop(), divider + 1, contentBottom(), UiTheme.BORDER);
    }
}
