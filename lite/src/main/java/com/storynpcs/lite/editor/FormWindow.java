package com.storynpcs.lite.editor;

import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.lite.window.TextWidth;
import com.storynpcs.lite.window.Window;
import io.papermc.paper.dialog.DialogResponseView;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A form of the mod as one of Minecraft's dialogs. What can be typed or switched is an input of the
 * dialog; everything else is a button below them. A dialog only tells what was typed when a button
 * is clicked, so every button takes that into the form first.
 */
abstract class FormWindow {
    static final String KEY = "gui.storynpcs.npc_form.";
    /** More options than this are easier to read in a list than to step through. */
    private static final int MAX_STEPPED_OPTIONS = 5;
    private static final int LONGEST_BUTTON = 60;
    /** Room for the text of a button in two columns, after a sign such as the one for removing. */
    private static final int BESIDE_A_SIGN = 126;
    private static final Pattern LIST_PART = Pattern.compile("\\.\\d+\\.");

    final Desk desk;
    private Component status;
    private boolean leaving;

    /** An input in the window, and what it showed. */
    private record Asked(String key, FormField field, String shown) {
        String answer(DialogResponseView answers) {
            if (field.kind() != FormField.Kind.TOGGLE) return answers.getText(key);
            Boolean on = answers.getBoolean(key);
            return on == null ? null : on.toString();
        }
    }

    FormWindow(Desk desk) { this.desk = desk; }

    // ---- what a form provides ----

    abstract Component title();
    abstract FormInput input();
    abstract EditorCatalog catalog();
    abstract List<FormField> rows(boolean all);
    abstract boolean isDirty();
    /** Sends the form to the server, or says with {@link #say} why it cannot. */
    abstract void save();
    /** Goes where the form was opened from. */
    abstract void closed();
    /** Does what the form cannot do by itself, and shows the next window. */
    void act(FormField.Action action) { show(); }
    /** Lines above the form. */
    void head(Window window) {}
    /** Buttons of its own, made with {@link #button}. */
    void buttons(Window window, Buttons add) {}
    Component closeLabel() { return Component.translatable(KEY + "close"); }
    Component saveLabel() { return Component.translatable(KEY + "save"); }

    /** Adds a button that takes what was typed before it does its work. */
    interface Buttons { void add(Component label, Component hint, Runnable action); }

    // ---- the window ----

    void show() {
        Window window = new Window(desk.player, title()).columns(2);
        sayStatus(window);
        head(window);
        List<FormField> rows = rows(desk.showsAll);
        List<Name> names = names(rows);
        List<Asked> asked = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) ask(window, rows.get(i), names.get(i).full(), asked);

        Buttons add = (label, hint, action) -> window.button(label, hint, answers -> {
            take(answers, asked);
            leaving = false;
            action.run();
        });
        add.add(saveLabel(), null, () -> {
            save();
            // Saving an entry of a list closes its form.
            if (desk.player.hasDisconnected() || isDone()) return;
            show();
        });
        if (!asked.isEmpty()) {
            add.add(Component.translatable("gui.storynpcs.lite.update"),
                    Component.translatable("gui.storynpcs.lite.update.hint"), this::show);
        }
        if (rows(true).size() != rows(false).size()) {
            String other = desk.showsAll ? "show_simple" : "show_all";
            add.add(Component.translatable("gui.storynpcs.lite." + other), Component.translatable(KEY + other + ".hint"), () -> {
                desk.showsAll = !desk.showsAll;
                show();
            });
        }
        Set<String> sides = new HashSet<>();
        for (int i = 0; i < rows.size(); i++) offer(add, rows.get(i), names.get(i), sides);
        buttons(window, add);
        window.exit(closeLabel(), answers -> {
            take(answers, asked);
            close();
        }).open();
    }

    /** Whether the form has closed itself while saving. */
    boolean isDone() { return false; }

    /** Something to tell the author in the next window. */
    void say(Component message, ChatFormatting color) { status = message.copy().withStyle(color); }

    void sayStatus(Window window) {
        if (status != null) window.say(status);
        else if (isDirty()) window.say(Component.translatable(KEY + "unsaved").withStyle(ChatFormatting.YELLOW));
        status = null;
    }

    void saved(boolean success, String message) {
        if (success) say(Component.translatable(KEY + "saved"), ChatFormatting.GREEN);
        else say(Component.literal(message), ChatFormatting.RED);
    }

    /** Says why the form cannot be saved, and makes sure that the row is there to be mended. */
    void sayProblem(FormField field, FormText why, int count) {
        if (field == null) {
            say(Lists.text(why), ChatFormatting.RED);
            return;
        }
        if (field.isAdvanced()) desk.showsAll = true;
        say(Component.translatableEscape(KEY + "problem", desk.words(Lists.text(field.label())), Lists.text(why), count),
                ChatFormatting.RED);
    }

    /** Unsaved work is only dropped by closing twice. */
    void close() {
        if (isDirty() && !leaving) {
            leaving = true;
            say(Component.translatable(KEY + "close_again"), ChatFormatting.YELLOW);
            show();
            return;
        }
        closed();
    }

    /** What a row is called where its neighbours cannot be seen, and the row it belongs to, such as "Answer 1". */
    private record Name(String full, String owner) {}

    private List<Name> names(List<FormField> rows) {
        List<Name> names = new ArrayList<>();
        List<String> headers = new ArrayList<>();
        Map<String, Integer> uses = new HashMap<>();
        Map<String, String> open = new HashMap<>();
        String above = "";
        String header = "";
        int more = 1;
        for (FormField row : rows) {
            Component label = Lists.text(row.label());
            String own = desk.words(label);
            Name name = new Name(own, own);
            String line = openLine(open, row.id());
            if (row.kind() == FormField.Kind.ENTRY && Boolean.parseBoolean(input().value(row))) {
                open.put(row.id() + ".", own.split(", ")[0]);
            }
            if (row.kind() == FormField.Kind.HEADER) {
                header = own;
            } else if (line != null && row.kind() != FormField.Kind.NOTE && !own.isEmpty()) {
                name = new Name(line + ": " + own, line + ": " + own);
            } else if (own.isEmpty()) {
                name = new Name(above + " " + ++more, above + " " + more);
            } else if (label.getString().startsWith(" ") && !above.isEmpty()) {
                name = new Name(above + ": " + own, above);
            } else if (row.holdsValue()) {
                // "Step 2: to level" is named "Step 2" by the rows below it.
                above = own.split(": ")[0];
                more = 1;
            }
            names.add(name);
            headers.add(header);
            uses.merge(name.full(), 1, Integer::sum);
        }
        // Two rows of the same name are told apart by what stands above them.
        for (int i = 0; i < names.size(); i++) {
            String full = names.get(i).full();
            if (uses.getOrDefault(full, 0) < 2 || rows.get(i).kind() == FormField.Kind.HEADER) continue;
            String place = part(rows, names, i);
            if (place.isEmpty()) place = !headers.get(i).isEmpty() ? headers.get(i) : i > 0 ? names.get(i - 1).full() : "";
            if (!place.isEmpty()) names.set(i, new Name(place + ": " + full, place + ": " + names.get(i).owner()));
        }
        return names;
    }

    /** The numbered part of a list that a row belongs to: "Step 2" for "role.smith_step.1.if.0.value", or nothing. */
    private static String part(List<FormField> rows, List<Name> names, int row) {
        Matcher number = LIST_PART.matcher(rows.get(row).id());
        if (!number.find()) return "";
        String part = rows.get(row).id().substring(0, number.end());
        int first = 0;
        while (!rows.get(first).id().startsWith(part)) first++;
        String place = names.get(first).owner().split(": ")[0];
        return names.get(row).full().startsWith(place) ? "" : place;
    }

    /** The opened line that a row belongs to: a dialog has no indents. */
    private static String openLine(Map<String, String> open, String row) {
        return open.keySet().stream().filter(row::startsWith).max(Comparator.comparingInt(String::length)).map(open::get).orElse(null);
    }

    private void ask(Window window, FormField field, String name, List<Asked> asked) {
        String value = input().value(field);
        String key = "f" + asked.size();
        switch (field.kind()) {
            case NOTE -> {
                // Texts stand above everything else here, so one that leads over to the rows below it leads nowhere.
                if (!name.endsWith(":")) window.say(Component.literal(name).withStyle(ChatFormatting.GRAY));
            }
            case TEXT, NUMBER, COLOR -> {
                String shown = cut(value, field.maxLength());
                window.line(key, label(field, name, value), shown, field.maxLength());
                asked.add(new Asked(key, field, shown));
            }
            case PARAGRAPH -> {
                String shown = cut(value, field.maxLength());
                window.lines(key, label(field, name, value), shown, field.maxLength());
                asked.add(new Asked(key, field, shown));
            }
            case TOGGLE -> {
                window.toggle(key, label(field, name, value), Boolean.parseBoolean(value));
                asked.add(new Asked(key, field, String.valueOf(Boolean.parseBoolean(value))));
            }
            case CHOICE -> {
                if (isListed(field)) return;
                Map<String, Component> options = new LinkedHashMap<>();
                if (field.options().stream().noneMatch(option -> option.value().equals(value))) {
                    options.put(value, Component.translatable(KEY + "pick"));
                }
                field.options().forEach(option -> options.put(option.value(), Lists.text(option.label())));
                window.choice(key, label(field, name, value), options, value);
                asked.add(new Asked(key, field, value));
            }
            default -> {}
        }
    }

    private static String cut(String value, int longest) {
        return value.length() > longest ? value.substring(0, longest) : value;
    }

    private static boolean isListed(FormField field) {
        return field.isListed() || field.options().size() > MAX_STEPPED_OPTIONS || field.options().isEmpty();
    }

    /** The name of an input with its unit, what it means empty, and what is wrong with it. */
    private Component label(FormField field, String name, String value) {
        MutableComponent label = Component.literal(name);
        if (field.unit() != null) label.append(" (").append(Lists.text(field.unit())).append(")");
        if (field.whenEmpty() != null && value.isEmpty()) {
            label.append(Component.literal(" ").append(Lists.text(field.whenEmpty())).withStyle(ChatFormatting.GRAY));
        }
        FormText error = input().error(field);
        if (field.kind() == FormField.Kind.COLOR && error == null) {
            label.append(Component.literal(" ■").withColor(Integer.parseInt(value.replace("#", ""), 16)));
        }
        if (error != null) label.append(": ").append(Lists.text(error)).withStyle(ChatFormatting.RED);
        if (field.hint() != null) {
            label.withStyle(style -> style.withHoverEvent(new HoverEvent.ShowText(Lists.text(field.hint()))));
        }
        return label;
    }

    /** Takes what was typed or switched since the window opened. */
    private void take(DialogResponseView answers, List<Asked> asked) {
        if (answers == null) return;
        for (Asked one : asked) {
            String now = one.answer(answers);
            if (now == null || now.equals(one.shown())) continue;
            leaving = false;
            input().set(one.field(), now);
        }
    }

    /** The buttons of a row. @param sides those that are there already, so that no two have the same name */
    private void offer(Buttons add, FormField field, Name names, Set<String> sides) {
        String name = names.full();
        String owner = shortened(names.owner());
        Component hint = field.hint() == null ? null : Lists.text(field.hint());
        String value = input().value(field);
        switch (field.kind()) {
            case PICK -> add.add(named(name, value.isEmpty()
                    ? desk.words(field.whenEmpty() != null ? Lists.text(field.whenEmpty()) : Component.translatable(KEY + "pick"))
                    : Lists.label(desk.player, field.source(), value, catalog()), input().error(field)), hint, () -> pick(field, name));
            case CHOICE -> {
                if (isListed(field)) {
                    add.add(named(name, desk.words(value.isEmpty() ? Component.translatable(KEY + "pick")
                            : Lists.text(field.optionLabel(value))), input().error(field)), hint, () -> chooseOption(field, name));
                }
            }
            case ACTION -> add.add(Component.literal(shortened(name)), hint, () -> press(field));
            case ENTRY -> add.add(Component.literal(Boolean.parseBoolean(value) ? "▼ " : "▶ ").append(TextWidth.cut(name, BESIDE_A_SIGN)),
                    Component.literal(name), () -> press(field));
            default -> {}
        }
        for (FormField.Side side : field.sides()) {
            // An arrow or a plus says nothing without the row that it stands in.
            boolean isSign = side.label().key() == null && side.hint() != null;
            Component does = Lists.text(isSign ? side.hint() : side.label());
            boolean isTaken = !sides.add(owner + ": " + desk.words(does));
            add.add(Component.literal((isTaken ? shortened(name) : owner) + ": ").append(does),
                    side.hint() == null ? null : Lists.text(side.hint()), () -> change(side.run()));
        }
        if (field.hasItemData() && field.kind() != FormField.Kind.PICK) {
            add.add(Component.literal(shortened(name) + ": ").append(Component.translatable(KEY + "held")),
                    Component.translatable(KEY + "held.hint"), () -> takeHeld(field));
        }
        if (field.more() != null) {
            add.add(Component.literal("+ " + shortened(name)), Component.translatable(KEY + "talk.add_line"),
                    () -> change(field.more()));
        }
        if (field.remove() != null) {
            // Cut, because a longer one moves, and the sign that says what a click does goes out of sight.
            add.add(Component.literal("× " + TextWidth.cut(name, BESIDE_A_SIGN)).withStyle(ChatFormatting.RED),
                    Component.translatable(KEY + "remove").append(": " + name),
                    () -> change(field.remove()));
        }
    }

    private static Component named(String name, String value, FormText error) {
        MutableComponent label = Component.literal(shortened(name) + ": ")
                .append(Component.literal(shortened(value)).withStyle(ChatFormatting.YELLOW));
        return error == null ? label : label.withStyle(ChatFormatting.RED);
    }

    static String shortened(String text) {
        return text.length() > LONGEST_BUTTON ? text.substring(0, LONGEST_BUTTON - 1) + "…" : text;
    }

    // ---- changes ----

    void change(Runnable change) {
        input().run(change);
        show();
    }

    private void press(FormField field) {
        if (field.run() != null) change(field.run());
        else act(field.action());
    }

    private void set(FormField field, String value) {
        input().set(field, value);
        show();
    }

    private void takeHeld(FormField field) {
        Lists.held(desk.player).ifPresentOrElse(item -> input().set(field, item.toString()),
                () -> say(Component.translatable(KEY + "held.empty"), ChatFormatting.YELLOW));
        show();
    }

    private void pick(FormField field, String name) {
        Picker picker = new Picker(desk, Component.literal(name), Lists.entries(desk.player, field.source(), catalog()),
                value -> {
                    if (field.source() == FormField.Source.SOUND) play(value);
                    set(field, value);
                }, this::show).chosen(input().value(field)).orTyped();
        if (field.hasItemData()) picker.orHeld();
        if (!field.isRequired()) {
            picker.orNone(field.whenEmpty() != null ? Lists.text(field.whenEmpty()) : Component.translatable(KEY + "option.none"));
        }
        picker.show();
    }

    private void play(String sound) {
        Identifier id = Identifier.tryParse(sound);
        if (id != null) BuiltInRegistries.SOUND_EVENT.getOptional(id).ifPresent(found ->
                desk.player.getBukkitEntity().playSound(desk.player.getBukkitEntity(), id.toString(), 1, 1));
    }

    private void chooseOption(FormField field, String name) {
        List<EditorCatalog.Entry> options = field.options().stream()
                .map(option -> new EditorCatalog.Entry(option.value(), desk.words(Lists.text(option.label())))).toList();
        new Picker(desk, Component.literal(name), options, value -> set(field, value), this::show)
                .chosen(input().value(field)).show();
    }
}
