package com.storynpcs.lite.window;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextWrapTest {
    @Test void breaksBetweenWordsAndKeepsParagraphs() {
        assertEquals(List.of("Honest work", "for honest", "pay.", "New notes", "daily."),
                TextWrap.of("Honest work for honest  pay.\nNew notes daily.", 11));
    }

    @Test void aWordThatIsTooLongStandsAlone() {
        assertEquals(List.of("a", "Donaudampfschiff", "b"), TextWrap.of("a Donaudampfschiff b", 6));
    }

    @Test void nothingGivesNoLines() { assertEquals(List.of(), TextWrap.of("  \n ", 10)); }
}
