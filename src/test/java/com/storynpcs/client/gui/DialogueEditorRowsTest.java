package com.storynpcs.client.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DialogueEditorRowsTest {

    @Test
    void everyRowOfALongListCanBeReachedByClickingTheVisibleOnes() {
        assertEquals(0, DialogueEditorScreen.firstListRow(-1, 0));
        assertEquals(0, DialogueEditorScreen.firstListRow(3, 4));
        // Selecting the last visible row moves the list on, up to its end.
        assertEquals(2, DialogueEditorScreen.firstListRow(3, 9));
        assertEquals(5, DialogueEditorScreen.firstListRow(8, 9));
        // And selecting the first visible row moves it back.
        assertEquals(4, DialogueEditorScreen.firstListRow(5, 9));
    }
}
