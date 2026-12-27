package com.storynpcs.client.gui;

import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.FlatButton;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.client.ui.widgets.SelectableList;
import com.storynpcs.client.ui.widgets.SelectionModel;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.world.WorldSection;
import com.storynpcs.network.ClientboundWorldListPayload;
import com.storynpcs.network.ClientboundWorldListPayload.Row;
import com.storynpcs.network.ClientboundWorldResultPayload;
import com.storynpcs.network.ServerboundWorldPayload;
import com.storynpcs.network.ServerboundWorldPayload.Action;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Everything that StoryNPCs has in this world, on one screen: the kinds on the
 * left, what there is of the open kind on the right, and what can be done with
 * the selected one below it.
 */
public final class WorldScreen extends UiScreen {

    private static final int SIDEBAR_W = 88;
    private static final int SIDEBAR_ROW_H = 18;
    private static final int SCROLLBAR_W = 3;
    private static final int ENTRY_H = 22;
    private static final int CLICK_AGAIN_MS = 5000;

    /** Where the list and the search stood, so coming back from an editor or another kind loses nothing. */
    private static final class Place {
        final SelectionModel<String> selection = new SelectionModel<>();
        final ScrollState scroll = new ScrollState();
        String search = "";
        /** Null until the server has answered. */
        List<Row> rows;
    }

    private final Map<WorldSection, Place> places = new EnumMap<>(WorldSection.class);
    private final List<FlatButton> needSelection = new ArrayList<>();
    private final List<WorldSection> sections;
    private final List<FlatButton> sectionButtons = new ArrayList<>();
    private final ScrollState sectionScroll = new ScrollState();
    private WorldSection section;
    private SelectableList<Row, String> list;
    private FlatButton freezeOrPlay;
    private List<Row> shown = List.of();
    private String armedId;
    private long armedUntilMs;
    private Component arrivedMessage;

    /** @param sections what the player may use, at least one */
    public WorldScreen(List<WorldSection> sections) {
        super(Component.translatable("gui.storynpcs.world.title"));
        for (WorldSection one : WorldSection.values()) places.put(one, new Place());
        this.sections = sections;
        section = sections.getFirst();
    }

    private Place place() { return places.get(section); }

    static UUID send(Action action, WorldSection section, String id, String text) {
        UUID request = UUID.randomUUID();
        PacketDistributor.sendToServer(new ServerboundWorldPayload(request, action, section, id, text, 0));
        return request;
    }

    private void send(Action action, String id) { send(action, section, id, ""); }

    // ---- layout ----

    @Override
    protected void initContent() {
        addSections();
        int left = listLeft();
        int width = contentRight() - left;
        EditBox search = new EditBox(this.font, left, contentTop(), width, UiTheme.BUTTON_H,
                Component.translatable("gui.storynpcs.npc_form.picker.search"));
        search.setHint(Component.translatable("gui.storynpcs.npc_form.picker.search").withColor(UiTheme.TEXT_MUTED));
        search.setValue(place().search);
        search.setResponder(text -> {
            place().search = text;
            filter();
        });
        addRenderableWidget(search);

        int top = contentTop() + UiTheme.BUTTON_H + UiTheme.PAD_S;
        list = new SelectableList<>(left, top, width, buttonsY() - UiTheme.PAD_S - top, ENTRY_H, Row::id, Row::label,
                place().selection, place().scroll);
        list.setDetailRenderer(Row::detail);
        list.setOnSelect(row -> selectionChanged());
        list.setOnActivate(this::open);
        addRenderableWidget(list);
        addButtons(left, width);
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.close"), b -> onClose());
        filter();
        if (arrivedMessage != null) {
            echo(arrivedMessage, 4000);
            arrivedMessage = null;
        }
        send(Action.LIST, "");
    }

    /** Small windows have less room than all sections need; the mouse wheel shows the others. */
    private void addSections() {
        sectionButtons.clear();
        sectionScroll.setContentSize(sections.size());
        sectionScroll.setViewportSize(Math.max(1, (contentBottom() - contentTop() + UiTheme.PAD_S) / SIDEBAR_ROW_H));
        int width = SIDEBAR_W - (sectionScroll.scrollable() ? SCROLLBAR_W + 1 : 0);
        for (WorldSection one : sections) {
            FlatButton button = FlatButton.of(PickLists.text(one.label()), contentLeft(), contentTop(), width,
                    () -> openSection(one)).leftAligned().chosen(one == section);
            button.setTooltip(Tooltip.create(about(one)));
            sectionButtons.add(addRenderableWidget(button));
        }
        placeSections();
    }

    private void placeSections() {
        for (int i = 0; i < sectionButtons.size(); i++) {
            int row = i - sectionScroll.offset();
            sectionButtons.get(i).visible = row >= 0 && row < sectionScroll.viewportSize();
            sectionButtons.get(i).setY(contentTop() + row * SIDEBAR_ROW_H);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX < listLeft() - UiTheme.PAD_S && sectionScroll.wheel(scrollY)) {
            placeSections();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private static Component about(WorldSection section) {
        return Component.translatable("gui.storynpcs.world.about." + section.key());
    }

    private int listLeft() { return contentLeft() + SIDEBAR_W + UiTheme.PAD_M; }

    private int buttonsY() { return contentBottom() - UiTheme.BUTTON_H; }

    private void openSection(WorldSection section) {
        this.section = section;
        armedId = null;
        rebuildWidgets();
    }

    private record Command(String label, boolean onSelected, Runnable run) {}

    private void addButtons(int left, int width) {
        List<Command> commands = new ArrayList<>();
        switch (section) {
            case NPCS -> {
                commands.add(new Command("new_here", false, this::create));
                commands.add(new Command("edit", true, this::openSelected));
                commands.add(new Command("go_there", true, () -> send(Action.GO_THERE, selectedId())));
                commands.add(new Command("more", true, this::moreForNpc));
                commands.add(new Command("remove", true, this::delete));
            }
            case PLAYERS, HISTORY -> commands.add(new Command("open", true, this::openSelected));
            case REGIONS, TRAVEL, SPAWNERS -> {
                commands.add(new Command("new_here", false, this::create));
                commands.add(new Command("edit", true, this::openSelected));
                commands.add(new Command("go_there", true, () -> send(Action.GO_THERE, selectedId())));
                commands.add(new Command("versions", true, () -> send(Action.VERSIONS, selectedId())));
                commands.add(new Command("delete", true, this::delete));
            }
            case SCENES -> {
                commands.add(new Command("new", false, this::create));
                commands.add(new Command("edit", true, this::openSelected));
                commands.add(new Command("play", true, this::playOrStop));
                commands.add(new Command("versions", true, () -> send(Action.VERSIONS, selectedId())));
                commands.add(new Command("delete", true, this::delete));
            }
            case EVENTS -> {
                commands.add(new Command("new_here", false, this::create));
                commands.add(new Command("edit", true, this::openSelected));
                commands.add(new Command("start", true, this::playOrStop));
                commands.add(new Command("go_there", true, () -> send(Action.GO_THERE, selectedId())));
                commands.add(new Command("versions", true, () -> send(Action.VERSIONS, selectedId())));
                commands.add(new Command("delete", true, this::delete));
            }
            case DUNGEONS -> {
                commands.add(new Command("new", false, this::create));
                commands.add(new Command("edit", true, this::openSelected));
                commands.add(new Command("build", true, () -> send(Action.GO_THERE, selectedId())));
                commands.add(new Command("versions", true, () -> send(Action.VERSIONS, selectedId())));
                commands.add(new Command("delete", true, this::delete));
            }
            case WILD, RECIPES, BOARDS, TITLES -> {
                commands.add(new Command("new", false, this::create));
                commands.add(new Command("edit", true, this::openSelected));
                commands.add(new Command("versions", true, () -> send(Action.VERSIONS, selectedId())));
                commands.add(new Command("delete", true, this::delete));
            }
            case DIALOGUES, QUESTS, FACTIONS -> {
                commands.add(new Command("new", false, this::create));
                commands.add(new Command("edit", true, this::openSelected));
                commands.add(new Command("versions", true, () -> send(Action.VERSIONS, selectedId())));
            }
        }
        needSelection.clear();
        freezeOrPlay = null;
        int gap = commands.size() > 5 ? UiTheme.PAD_XS : UiTheme.PAD_S;
        int each = Math.min(80, (width - gap * (commands.size() - 1)) / commands.size());
        for (int i = 0; i < commands.size(); i++) {
            Command command = commands.get(i);
            FlatButton button = FlatButton.of(Component.translatable("gui.storynpcs.world." + command.label()),
                    left + i * (each + gap), buttonsY(), each, command.run());
            if (command.onSelected()) needSelection.add(button);
            if (command.label().equals("play") || command.label().equals("start")) freezeOrPlay = button;
            addRenderableWidget(button);
        }
    }

    // ---- the list ----

    public void showList(ClientboundWorldListPayload payload) {
        places.get(payload.section()).rows = payload.rows();
        if (payload.section() == section) filter();
    }

    private void filter() {
        String[] words = place().search.toLowerCase(Locale.ROOT).trim().split("\\s+");
        shown = new ArrayList<>();
        for (Row row : place().rows == null ? List.<Row>of() : place().rows) {
            String text = (row.label().getString() + " " + row.detail().getString()).toLowerCase(Locale.ROOT);
            boolean matches = true;
            for (String word : words) matches &= text.contains(word);
            if (matches) shown.add(row);
        }
        list.setRows(shown);
        selectionChanged();
    }

    private void selectionChanged() {
        Row row = list.selectedRow();
        for (FlatButton button : needSelection) button.active = row != null;
        if (freezeOrPlay != null) {
            freezeOrPlay.setMessage(Component.translatable("gui.storynpcs.world."
                    + (row != null && row.active() ? "stop" : section == WorldSection.EVENTS ? "start" : "play")));
        }
    }

    private String selectedId() {
        Row row = list.selectedRow();
        return row == null ? "" : row.id();
    }

    // ---- what the buttons do ----

    private void openSelected() {
        if (list.selectedRow() != null) open(list.selectedRow());
    }

    private void open(Row row) {
        send(Action.OPEN, row.id());
    }

    private void create() {
        send(Action.CREATE, section, "", Component.translatable("gui.storynpcs.world.new." + section.key()).getString());
    }

    private void playOrStop() {
        Row row = list.selectedRow();
        if (row != null) send(row.active() ? Action.STOP : Action.PLAY, row.id());
    }

    /** The second click does it. */
    private void delete() {
        String id = selectedId();
        if (id.isEmpty()) return;
        if (!id.equals(armedId) || System.currentTimeMillis() >= armedUntilMs) {
            armedId = id;
            armedUntilMs = System.currentTimeMillis() + CLICK_AGAIN_MS;
            echo(Component.translatable("gui.storynpcs.world." + (section == WorldSection.NPCS
                    ? "remove_again" : "delete_again")).withColor(UiTheme.WARNING), CLICK_AGAIN_MS);
            return;
        }
        armedId = null;
        send(Action.DELETE, id);
    }

    private void moreForNpc() {
        Row npc = list.selectedRow();
        if (npc == null) return;
        List<EditorCatalog.Entry> choices = new ArrayList<>();
        for (Action action : List.of(Action.BRING, Action.FREEZE, Action.RESET, Action.FOLLOW, Action.VERSIONS)) {
            String key = action == Action.FREEZE && npc.active() ? "let_go" : action.name().toLowerCase(Locale.ROOT);
            choices.add(new EditorCatalog.Entry(action.name(),
                    Component.translatable("gui.storynpcs.world.npc." + key).getString()));
        }
        minecraft.setScreen(new PickerScreen(npc.label(), this, choices, "", false, false, false, chosen -> {
            Action action = Action.valueOf(chosen);
            // The list closes after this; the next one opens on top of what is there then.
            if (action == Action.FOLLOW) minecraft.tell(() -> chooseLeader(npc));
            else send(action, npc.id());
        }));
    }

    private void chooseLeader(Row npc) {
        List<EditorCatalog.Entry> others = place().rows.stream().filter(row -> !row.id().equals(npc.id()))
                .map(row -> new EditorCatalog.Entry(row.id(),
                        row.label().getString() + " (" + row.detail().getString() + ")")).toList();
        minecraft.setScreen(new PickerScreen(
                Component.translatableEscape("gui.storynpcs.world.npc.follow_whom", npc.label()), this, others, "",
                true, false, false, leader -> send(Action.FOLLOW, WorldSection.NPCS, npc.id(), leader)));
    }

    // ---- answers ----

    public void onResult(ClientboundWorldResultPayload result) {
        if (!result.success()) {
            echo(result.message().copy().withColor(UiTheme.DANGER), 8000);
            return;
        }
        if (result.action() == Action.GO_THERE || result.action() == Action.PLAY) {
            minecraft.setScreen(null);
            if (minecraft.player != null) minecraft.player.displayClientMessage(result.message(), true);
            return;
        }
        echo(result.message().copy().withColor(UiTheme.SUCCESS), 4000);
        send(Action.LIST, "");
    }

    /** Says something once this screen is back, such as what happened in a form. */
    void sayOnReturn(Component message) { arrivedMessage = message; }

    // ---- drawing ----

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int divider = listLeft() - UiTheme.PAD_S;
        graphics.fill(divider, contentTop(), divider + 1, contentBottom(), UiTheme.BORDER);
        if (sectionScroll.scrollable()) {
            int track = contentBottom() - contentTop(), thumb = track * sectionScroll.viewportSize() / sectionScroll.contentSize();
            int x = contentLeft() + SIDEBAR_W - SCROLLBAR_W;
            int y = contentTop() + (track - thumb) * sectionScroll.offset() / sectionScroll.maxOffset();
            graphics.fill(x, y, x + SCROLLBAR_W, y + thumb, UiTheme.BORDER);
        }
        if (!shown.isEmpty()) return;
        Component message = place().rows == null ? Component.translatable("gui.storynpcs.world.loading")
                : place().rows.isEmpty() ? Component.translatable("gui.storynpcs.world.none." + section.key())
                : Component.translatable("gui.storynpcs.world.not_found");
        int width = contentRight() - listLeft();
        int y = contentTop() + UiTheme.BUTTON_H + UiTheme.PAD_XL;
        for (Component paragraph : place().rows != null && place().rows.isEmpty()
                ? List.of(message, about(section)) : List.of(message)) {
            for (var line : this.font.split(paragraph, width - 2 * UiTheme.PAD_L)) {
                graphics.drawCenteredString(this.font, line, listLeft() + width / 2, y,
                        paragraph == message ? UiTheme.TEXT : UiTheme.TEXT_MUTED);
                y += this.font.lineHeight + 2;
            }
            y += UiTheme.PAD_S;
        }
    }
}
