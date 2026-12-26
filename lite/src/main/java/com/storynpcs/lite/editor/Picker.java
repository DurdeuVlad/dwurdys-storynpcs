package com.storynpcs.lite.editor;

import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.lite.window.Window;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** A list to choose one thing from, with a search. */
final class Picker {
    private static final int PER_PAGE = 40;
    private static final String KEY = "gui.storynpcs.npc_form.";

    private final Desk desk;
    private final Component title;
    private final List<EditorCatalog.Entry> all;
    private final Consumer<String> choose;
    private final Runnable back;
    private String chosen = "";
    private Component none;
    private boolean typed;
    private boolean held;
    private Component problem;
    private String search = "";
    private int page;

    /** @param choose gets the id, and shows the next window */
    Picker(Desk desk, Component title, List<EditorCatalog.Entry> all, Consumer<String> choose, Runnable back) {
        this.desk = desk;
        this.title = title;
        this.all = all;
        this.choose = choose;
        this.back = back;
    }

    /** Marks what is chosen now. */
    Picker chosen(String id) {
        chosen = id;
        return this;
    }

    /** Offers to choose nothing. */
    Picker orNone(Component label) {
        none = label;
        return this;
    }

    /** Takes an id that is not in the list as well. */
    Picker orTyped() {
        typed = true;
        return this;
    }

    /** Offers the item in the hand, with its name and enchantments. */
    Picker orHeld() {
        held = true;
        return this;
    }

    void show() {
        String[] words = search.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<EditorCatalog.Entry> found = all.stream().filter(entry -> matches(entry, words)).toList();
        int pages = Math.max(1, (found.size() + PER_PAGE - 1) / PER_PAGE);
        page = Math.clamp(page, 0, pages - 1);

        Window window = new Window(desk.player, title).columns(2);
        if (problem != null) window.say(problem);
        problem = null;
        if (all.isEmpty()) window.say(Component.translatable(KEY + "picker.none_yet"));
        else if (found.isEmpty()) window.say(Component.translatable(KEY + "picker.nothing_found"));
        boolean searches = typed || all.size() > PER_PAGE / 2;
        if (searches) {
            window.line("search", Component.translatable(KEY + "picker.search"), search, 256);
            window.button(Component.translatable(KEY + "picker.search"), null, answer -> {
                search = said(answer == null ? null : answer.getText("search"));
                page = 0;
                show();
            });
        }
        if (typed) {
            window.button(Component.translatable(KEY + "picker.use_typed"), null, answer -> {
                String id = said(answer == null ? null : answer.getText("search")).trim();
                if (id.isEmpty()) show();
                else choose.accept(id);
            });
        }
        if (held) window.button(Component.translatable(KEY + "held"), Component.translatable(KEY + "held.hint"), answer -> takeHeld());
        if (none != null) window.button(none, null, answer -> choose.accept(""));
        for (EditorCatalog.Entry entry : found.subList(page * PER_PAGE, Math.min(found.size(), (page + 1) * PER_PAGE))) {
            Component label = Component.literal(entry.label() == null || entry.label().isBlank() ? entry.id() : entry.label());
            window.button(entry.id().equals(chosen) ? label.copy().withStyle(ChatFormatting.YELLOW) : label,
                    Component.literal(entry.id()), answer -> choose.accept(entry.id()));
        }
        if (page > 0) turn(window, "gui.storynpcs.lite.previous", -1, pages);
        if (page < pages - 1) turn(window, "gui.storynpcs.lite.next", 1, pages);
        window.exit(Component.translatable(KEY + "back"), back).open();
    }

    private void turn(Window window, String label, int by, int pages) {
        window.button(Component.translatable(label, page + 1 + by, pages), () -> {
            page += by;
            show();
        });
    }

    private void takeHeld() {
        Lists.held(desk.player).ifPresentOrElse(item -> choose.accept(item.toString()), () -> {
            problem = Component.translatable(KEY + "held.empty").withStyle(ChatFormatting.YELLOW);
            show();
        });
    }

    private static String said(String text) { return text == null ? "" : text; }

    private static boolean matches(EditorCatalog.Entry entry, String[] words) {
        String text = (entry.id() + " " + entry.label()).toLowerCase(Locale.ROOT);
        for (String word : words) {
            if (!text.contains(word)) return false;
        }
        return true;
    }
}
