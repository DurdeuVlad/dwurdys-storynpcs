package com.storynpcs.lite.editor;

import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.world.WorldSection;
import com.storynpcs.lite.window.Window;
import com.storynpcs.network.ClientboundWorldListPayload.Row;
import com.storynpcs.network.ClientboundWorldListPayload;
import com.storynpcs.network.ClientboundWorldResultPayload;
import com.storynpcs.network.ServerboundWorldPayload.Action;
import com.storynpcs.network.ServerboundWorldPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Everything that StoryNPCs has in this world: the kinds, what there is of each, and what can be done with it. */
final class WorldHub {
    private static final String TEXT = "gui.storynpcs.world.";
    private static final int PER_PAGE = 40;

    private final Desk desk;
    private final Runnable back;
    private final List<WorldSection> sections;
    private WorldSection section;
    private List<Row> rows = List.of();
    private String search = "";
    private int page;
    private Row open;
    private boolean deleting;
    private Component status;

    /** @param sections what the player may use */
    WorldHub(Desk desk, List<WorldSection> sections) {
        this.desk = desk;
        this.sections = sections;
        back = desk.wayBack();
    }

    /** Shows the window that was open last, with what is true now. */
    void again() {
        if (section == null) sections();
        else list();
    }

    void sections() {
        section = null;
        open = null;
        Window window = new Window(desk.player, Component.translatable(TEXT + "title")).columns(2);
        sayStatus(window);
        for (WorldSection one : sections) {
            window.button(Lists.text(one.label()), Component.translatable(TEXT + "about." + one.key()), answer -> {
                section = one;
                search = "";
                page = 0;
                list();
            });
        }
        window.exit(Component.translatable("gui.storynpcs.npc_form.close"), () -> {
            desk.hub = null;
            back.run();
        }).open();
    }

    private void sayStatus(Window window) {
        if (status != null) window.say(status);
        status = null;
    }

    void say(Component message, ChatFormatting color) { status = message.copy().withStyle(color); }

    // ---- one kind ----

    private void list() {
        open = null;
        deleting = false;
        desk.entry = null;
        send(Action.LIST, section, "", "", 0);
        String[] words = search.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<Row> found = rows.stream().filter(row -> matches(row, words)).toList();
        int pages = Math.max(1, (found.size() + PER_PAGE - 1) / PER_PAGE);
        page = Math.clamp(page, 0, pages - 1);

        Window window = new Window(desk.player, Lists.text(section.label())).columns(2);
        sayStatus(window);
        window.say(Component.translatable(TEXT + "about." + section.key()).withStyle(ChatFormatting.GRAY));
        if (rows.isEmpty()) window.say(Component.translatable(TEXT + "none." + section.key()));
        else if (found.isEmpty()) window.say(Component.translatable(TEXT + "not_found"));
        if (section != WorldSection.PLAYERS && section != WorldSection.HISTORY) {
            window.button(Component.translatable(TEXT + "new." + section.key()).withStyle(ChatFormatting.GREEN), this::create);
        }
        if (!search.isEmpty() || rows.size() > PER_PAGE / 2) {
            Component label = Component.translatable("gui.storynpcs.npc_form.picker.search");
            window.line("search", label, search, 64);
            window.button(label, null, answer -> {
                search = answer.getText("search");
                page = 0;
                list();
            });
        }
        for (Row row : found.subList(page * PER_PAGE, Math.min(found.size(), (page + 1) * PER_PAGE))) {
            window.button(row.label(), row.detail(), answer -> one(row));
        }
        if (page > 0) turn(window, "previous", -1, pages);
        if (page < pages - 1) turn(window, "next", 1, pages);
        window.exit(Component.translatable("gui.storynpcs.npc_form.back"), this::sections).open();
    }

    private void turn(Window window, String label, int by, int pages) {
        window.button(Component.translatable("gui.storynpcs.lite." + label, page + 1 + by, pages), () -> {
            page += by;
            list();
        });
    }

    private static boolean matches(Row row, String[] words) {
        String text = (row.label().getString() + " " + row.detail().getString()).toLowerCase(Locale.ROOT);
        for (String word : words) {
            if (!text.contains(word)) return false;
        }
        return true;
    }

    void showList(ClientboundWorldListPayload payload) {
        if (payload.section() == section) rows = payload.rows();
    }

    private void create() {
        desk.from(this::again, () -> ask(Action.CREATE, "", desk.words(Component.translatable(TEXT + "new." + section.key()))));
    }

    // ---- one entry ----

    /** What can be done with an entry; one that can only be opened is opened at once. */
    private void one(Row row) {
        // Deleted in their own editors, which know what still uses them.
        boolean hasEditor = section == WorldSection.DIALOGUES || section == WorldSection.QUESTS || section == WorldSection.FACTIONS;
        boolean hasVersions = sections.contains(WorldSection.HISTORY);
        if (section == WorldSection.PLAYERS || section == WorldSection.HISTORY || hasEditor && !hasVersions) {
            edit(row);
            return;
        }
        open = row;
        Window window = new Window(desk.player, row.label()).columns(2);
        sayStatus(window);
        if (!row.detail().getString().isBlank()) window.say(row.detail());
        window.button(Component.translatable(TEXT + "edit"), () -> edit(row));
        switch (section) {
            case NPCS -> {
                does(window, "go_there", Action.GO_THERE, row);
                does(window, "npc.bring", Action.BRING, row);
                does(window, row.active() ? "npc.let_go" : "npc.freeze", Action.FREEZE, row);
                does(window, "npc.reset", Action.RESET, row);
                window.button(Component.translatable(TEXT + "npc.follow"), () -> chooseLeader(row));
            }
            case TRAVEL, SPAWNERS -> does(window, "go_there", Action.GO_THERE, row);
            case DUNGEONS -> does(window, "build", Action.GO_THERE, row);
            case SCENES -> does(window, row.active() ? "stop" : "play", row.active() ? Action.STOP : Action.PLAY, row);
            case EVENTS -> does(window, row.active() ? "stop" : "start", row.active() ? Action.STOP : Action.PLAY, row);
            default -> {}
        }
        if (hasVersions) {
            window.button(Component.translatable(TEXT + "versions"), () -> desk.from(this::again, () -> ask(Action.VERSIONS, row.id(), "")));
        }
        if (hasEditor) {
            window.exit(Component.translatable("gui.storynpcs.npc_form.back"), this::list).open();
            return;
        }
        String remove = section == WorldSection.NPCS ? "remove" : "delete";
        window.button(Component.translatable(TEXT + (deleting ? remove + "_again" : remove)).withStyle(ChatFormatting.RED), () -> {
            if (!deleting) {
                deleting = true;
                one(row);
                return;
            }
            ask(Action.DELETE, row.id(), "");
        });
        window.exit(Component.translatable("gui.storynpcs.npc_form.back"), this::list).open();
    }

    private void does(Window window, String label, Action action, Row row) {
        window.button(Component.translatable(TEXT + label), () -> ask(action, row.id(), ""));
    }

    private void edit(Row row) { desk.from(this::again, () -> ask(Action.OPEN, row.id(), "")); }

    private void chooseLeader(Row npc) {
        List<EditorCatalog.Entry> others = rows.stream().filter(row -> !row.id().equals(npc.id()))
                .map(row -> new EditorCatalog.Entry(row.id(), desk.words(row.label()) + " (" + desk.words(row.detail()) + ")"))
                .toList();
        new Picker(desk, Component.translatableEscape(TEXT + "npc.follow_whom", npc.label()), others,
                leader -> ask(Action.FOLLOW, npc.id(), leader), () -> one(npc))
                .orNone(Component.translatable("gui.storynpcs.npc_form.option.none")).show();
    }

    // ---- the server ----

    private void ask(Action action, String id, String text) { send(action, section, id, text, 0); }

    UUID send(Action action, WorldSection section, String id, String text, long revision) {
        UUID request = UUID.randomUUID();
        desk.send(new ServerboundWorldPayload(request, action, section, id, text, revision));
        return request;
    }

    void onResult(ClientboundWorldResultPayload result) {
        if (!result.success()) {
            say(result.message(), ChatFormatting.RED);
            if (open != null) one(open);
            else list();
            return;
        }
        if (result.action() == Action.GO_THERE || result.action() == Action.PLAY) {
            Window.close(desk.player);
            desk.player.displayClientMessage(result.message(), true);
            return;
        }
        say(result.message(), ChatFormatting.GREEN);
        list();
    }
}
