package com.storynpcs.lite.window;

import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextWidthTest {
    @Test void countsLettersAsTheGameDrawsThem() {
        assertEquals(0, TextWidth.of(""));
        assertEquals(6 + 2 + 3 + 3, TextWidth.of("Bill"));
        assertEquals(4 + 6 + 4, TextWidth.of("[5]"));
        assertEquals(18, TextWidth.of("\u4f60\u597d"));
    }

    @Test void cutsOnlyWhatIsTooLong() {
        assertEquals(Component.text("Short"), TextWidth.cut(Component.text("Short"), 100));
        assertEquals(Component.text("Pick your..."), TextWidth.cut(Component.text("Pick your reward"), 60));
    }
}
