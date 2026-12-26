package com.storynpcs.editor.form;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Checks that the texts of a form exist in English and are not cut off on the smallest screen. */
public final class FormTexts {

    private static final int BESIDE_A_SIDEBAR = 208;
    private static final int UNIT = 48;
    /** The narrowest value: beside a remove button. */
    private static final int VALUE = 92;

    private final Map<String, String> english;
    private final Set<String> missing = new TreeSet<>();
    private final Set<String> tooWide = new TreeSet<>();

    private final int wholeRow;

    public FormTexts(Map<String, String> english) { this(english, BESIDE_A_SIDEBAR); }

    /** @param wholeRow width of a row, from the start of its label to the end of its value */
    public FormTexts(Map<String, String> english, int wholeRow) {
        this.english = english;
        this.wholeRow = wholeRow;
    }

    public Set<String> missing() { return missing; }
    public Set<String> tooWide() { return tooWide; }

    /** @param labelRoom width that the screen gives to labels */
    public void check(FormField field, int labelRoom) {
        fits(field.label(), switch (field.kind()) {
            case NOTE, HEADER, ACTION, ENTRY, PARAGRAPH -> wholeRow;
            default -> labelRoom;
        });
        fits(field.unit(), UNIT);
        exists(field.hint());
        fits(field.whenEmpty(), VALUE);
        field.options().forEach(option -> fits(option.label(), field.isListed() ? VALUE + 40 : VALUE));
        field.sides().forEach(side -> {
            fits(side.label(), 30);
            exists(side.hint());
        });
    }

    public void exists(FormText text) {
        if (text == null || text.key() == null) return;
        if (!english.containsKey(text.key())) missing.add(text.key());
        for (Object arg : text.args()) if (arg instanceof FormText nested) exists(nested);
    }

    private void fits(FormText text, int room) {
        exists(text);
        if (text == null || text.key() == null || !english.containsKey(text.key())) return;
        String shown = english.get(text.key()).replace("%s", "10").replace("%%", "%");
        if (width(shown) > room) tooWide.add(shown + " (" + width(shown) + " of " + room + ")");
    }

    /** Width in the default Minecraft font. */
    private static int width(String text) {
        return text.chars().map(c -> "i!.,':;|".indexOf(c) >= 0 ? 2 : "l`".indexOf(c) >= 0 ? 3
                : "tI[]\" ".indexOf(c) >= 0 ? 4 : "fk(){}<>*".indexOf(c) >= 0 ? 5 : 6).sum();
    }
}
