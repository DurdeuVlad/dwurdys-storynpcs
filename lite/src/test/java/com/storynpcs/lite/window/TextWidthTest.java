package com.storynpcs.lite.window;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextWidthTest {
    @Test void countsLettersAsTheGameDrawsThem() {
        assertEquals(0, TextWidth.of(""));
        assertEquals(6 + 2 + 3 + 3, TextWidth.of("Bill"));
        assertEquals(4 + 6 + 4, TextWidth.of("[5]"));
        assertEquals(18, TextWidth.of("\u4f60\u597d"));
    }
}
