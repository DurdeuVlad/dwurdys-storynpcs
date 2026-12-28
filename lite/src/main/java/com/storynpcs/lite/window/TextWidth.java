package com.storynpcs.lite.window;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/** About how wide a text is on the screen of a player. The server does not have the font of the game. */
public final class TextWidth {
    private static final String MORE = "...";
    private static final int USUAL = 6;
    private static final int FULL = 9;
    private static final String NARROW_2 = "!',.:;i|";
    private static final String NARROW_3 = "`l";
    private static final String NARROW_4 = " ()*I[]t{}\"";
    private static final String NARROW_5 = "<>fk";

    private TextWidth() {}

    static int of(Component text) { return of(PlainTextComponentSerializer.plainText().serialize(text)); }

    static int of(String text) { return text.codePoints().map(TextWidth::of).sum(); }

    /** The text, or as much of it as there is room for. */
    static Component cut(Component text, int room) {
        String plain = PlainTextComponentSerializer.plainText().serialize(text), cut = cut(plain, room);
        return cut.equals(plain) ? text : Component.text(cut, text.style());
    }

    public static String cut(String plain, int room) {
        if (of(plain) <= room) return plain;
        int left = room - of(MORE), end = 0;
        while (end < plain.length()) {
            int letter = plain.codePointAt(end);
            left -= of(letter);
            if (left < 0) break;
            end += Character.charCount(letter);
        }
        return plain.substring(0, end).stripTrailing() + MORE;
    }

    private static int of(int letter) {
        if (letter >= 0x2E80) return FULL; // Chinese, Japanese and Korean, and pictures
        if (NARROW_2.indexOf(letter) >= 0) return 2;
        if (NARROW_3.indexOf(letter) >= 0) return 3;
        if (NARROW_4.indexOf(letter) >= 0) return 4;
        if (NARROW_5.indexOf(letter) >= 0) return 5;
        return USUAL;
    }
}
