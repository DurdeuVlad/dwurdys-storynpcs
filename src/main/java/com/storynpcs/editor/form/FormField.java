package com.storynpcs.editor.form;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * One row of an editor form. A row reads and writes its value as text; writing
 * throws {@link FormException} (or an {@link IllegalArgumentException} from the
 * domain) when the text is not usable, and leaves the definition as it was.
 */
public final class FormField {

    public enum Kind {
        HEADER, NOTE, TEXT, PARAGRAPH, NUMBER, COLOR, TOGGLE, CHOICE, PICK, ACTION,
        /** One item of a list as one line; a click opens or closes its rows. Its value is whether it is open. */
        ENTRY
    }

    /** Where the entries of a {@link Kind#PICK} row come from. */
    public enum Source {
        DIALOGUE, FACTION, NPC, QUEST, TRANSPORT, SCRIPT, ANIMATION, SPAWNABLE, SKIN, SCHEMATIC, RECIPE_GROUP,
        EVENT, SCENE, REGION, TITLE, BOARD, DUNGEON, SITE, CHECK,
        ITEM, BLOCK, DOOR, ENTITY, SOUND, EFFECT, PARTICLE, TEXTURE, MOB, MOB_TEXTURE, DIMENSION, BIOME,
        /** An NPC, the nearest player, or nobody. */
        SOMEBODY,
        /** An NPC of this world or a kind of mob. */
        HELPER,
        /** Whom a quest sends players to defeat: an NPC, a kind of mob or a faction. */
        ENEMY,
        /** Where a quest can send players: a travel place or a region. */
        PLACE,
        /** Every block that can be clicked, chests and beds too. */
        ANY_BLOCK;

        /** World content is sent along when the editor opens; the rest is known to every client. */
        public boolean fromWorld() { return ordinal() <= CHECK.ordinal(); }
    }

    /** Buttons that leave the form or need the game client. */
    public enum Action { CREATE_DIALOGUE, EDIT_DIALOGUE, OPEN_ITEMS, OPEN_TRADE, OPEN_RULES, OPEN_SKIN, OPEN_ANIMATIONS,
        COPY, PASTE, SAVE_COPY, START_BUILDING, RESET_BUILDING }

    /** A small button beside the value; its text and what it does on a click. */
    public record Side(FormText label, FormText hint, Runnable run) {}

    /** One value of a {@link Kind#CHOICE} row. */
    public record Option(String value, FormText label) {}

    /** Text that a row cannot take, with the reason to show. */
    public static final class FormException extends IllegalArgumentException {
        private final transient FormText text;

        public FormException(FormText text) {
            super(text.key() != null ? text.key() : text.literal());
            this.text = text;
        }

        public FormText text() { return text; }
    }

    private final String id;
    private final Kind kind;
    private FormText label;
    private FormText hint;
    private FormText unit;
    private FormText whenEmpty;
    private boolean advanced;
    private boolean required;
    private int maxLength = 256;
    private List<Option> options = List.of();
    private Source source;
    private Action action;
    private Runnable run;
    private Runnable remove;
    private boolean listed;
    private boolean itemData;
    private Predicate<String> accepts = value -> false;
    private final List<Side> sides = new ArrayList<>();
    private Runnable more;
    private Supplier<String> read = () -> "";
    private Consumer<String> write = value -> {};

    public FormField(String id, Kind kind, FormText label) {
        this.id = id;
        this.kind = kind;
        this.label = label;
    }

    public FormField hint(FormText hint) { this.hint = hint; return this; }
    /** What a number counts, such as "blocks"; one of the unit.* texts. */
    public FormField unit(String name) { this.unit = FormText.of("unit." + name); return this; }
    /** What it means to leave the row empty, shown in it while it is. */
    public FormField whenEmpty(FormText whenEmpty) { this.whenEmpty = whenEmpty; return this; }
    public FormField label(FormText label) { this.label = label; return this; }
    public FormField advanced() { this.advanced = true; return this; }
    public FormField advanced(boolean advanced) { this.advanced = advanced; return this; }
    public FormField required() { this.required = true; return this; }
    public FormField maxLength(int maxLength) { this.maxLength = maxLength; return this; }
    public FormField options(List<Option> options) { this.options = List.copyOf(options); return this; }
    public FormField source(Source source) { this.source = source; return this; }
    /** What an ACTION row does when the form alone cannot do it. */
    public FormField action(Action action) { this.action = action; return this; }
    public FormField run(Runnable run) { this.run = run; return this; }
    public FormField remove(Runnable remove) { this.remove = remove; return this; }
    public FormField more(Runnable more) { this.more = more; return this; }
    /** Options that are always chosen from a list, since they read better below each other. */
    public FormField listed() { this.listed = true; return this; }
    /** An item whose name and enchantments count too; the player can take it from their hand. */
    public FormField itemData() { this.itemData = true; return this; }
    public FormField side(FormText label, FormText hint, Runnable run) {
        sides.add(new Side(label, hint, run));
        return this;
    }
    public FormField bind(Supplier<String> read, Consumer<String> write) {
        this.read = read;
        this.write = write;
        return this;
    }

    public String id() { return id; }
    public Kind kind() { return kind; }
    public FormText label() { return label; }
    /** What the row does, for the tooltip; null when the label says it all. */
    public FormText hint() { return hint; }
    /** What the number counts, shown behind it; null when it has no unit. */
    public FormText unit() { return unit; }
    /** Shown in an empty row; null for the usual look. */
    public FormText whenEmpty() { return whenEmpty; }
    /** Shown only in "All" mode. */
    public boolean isAdvanced() { return advanced; }
    /** Must have a value before the form can be saved. */
    public boolean isRequired() { return required; }
    public int maxLength() { return maxLength; }
    public List<Option> options() { return options; }
    public Source source() { return source; }
    public Action action() { return action; }
    /** Work of an ACTION row that only changes the form, or null. */
    public Runnable run() { return run; }
    /** Takes this row out of its list, or null when the row is fixed. */
    public Runnable remove() { return remove; }
    /** Adds another row like this one below it, or null when the list cannot grow here. */
    public Runnable more() { return more; }
    public boolean isListed() { return listed; }
    public boolean hasItemData() { return itemData; }
    public List<Side> sides() { return List.copyOf(sides); }
    /** What a PICK row also takes when it is typed, besides ids. */
    public FormField accepts(Predicate<String> accepts) { this.accepts = accepts; return this; }
    public Predicate<String> accepts() { return accepts; }
    public boolean holdsValue() {
        return kind != Kind.HEADER && kind != Kind.NOTE && kind != Kind.ACTION;
    }

    /** What the definition holds now; {@link FormInput} knows what was typed. */
    public String read() { return read.get(); }
    public void write(String value) { write.accept(value); }

    /** Label of the option that is chosen now; the raw value when it is not a known option. */
    public FormText optionLabel(String value) {
        for (Option option : options) {
            if (option.value().equals(value)) return option.label();
        }
        return FormText.literal(value);
    }
}
