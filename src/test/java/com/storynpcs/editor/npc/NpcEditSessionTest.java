package com.storynpcs.editor.npc;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.editor.form.EditorCatalog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NpcEditSessionTest {

    private final NpcDefinition npc = new NpcDefinition(NamespacedId.of("storynpcs", "mira"), "Mira");
    private final NpcEditSession session = new NpcEditSession(npc, 4, EditorCatalog.EMPTY);

    @Test
    @DisplayName("Opening an NPC is not a change; editing and undoing by hand is not either")
    void dirty() {
        assertFalse(session.isDirty());
        npc.getDisplay().setName("Anna");
        assertTrue(session.isDirty());
        npc.getDisplay().setName("Mira");
        assertFalse(session.isDirty());
    }

    @Test
    @DisplayName("A save takes the revision of the last answer, whether it was accepted or not")
    void revisions() {
        npc.getDisplay().setName("Anna");
        var first = session.submit();
        assertEquals(4, first.expectedRevision());
        assertTrue(session.isSaving());
        assertTrue(session.onResult(first.requestId(), false, 9));
        assertTrue(session.isDirty(), "a rejected save is still unsaved");
        var second = session.submit();
        assertEquals(9, second.expectedRevision());
        assertTrue(session.onResult(second.requestId(), true, 10));
        assertFalse(session.isDirty());
        assertFalse(session.isSaving());
        assertEquals(10, session.revision());
    }

    @Test
    @DisplayName("What is typed while a save is under way stays unsaved")
    void editsDuringSave() {
        npc.getDisplay().setName("Anna");
        var save = session.submit();
        npc.getDisplay().setTitle("Baker");
        session.onResult(save.requestId(), true, 5);
        assertTrue(session.isDirty());
    }

    @Test
    @DisplayName("An answer to some other save is ignored")
    void foreignAnswer() {
        session.submit();
        assertFalse(session.onResult(UUID.randomUUID(), true, 99));
        assertEquals(4, session.revision());
    }

    @Test
    @DisplayName("An NPC from a starter counts as unsaved until the server has it")
    void started() {
        var started = NpcEditSession.started(npc, 1, EditorCatalog.EMPTY);
        assertTrue(started.isDirty());
        started.onResult(started.submit().requestId(), true, 2);
        assertFalse(started.isDirty());
    }

    @Test
    @DisplayName("a painting is sent once, and only while the NPC wears it")
    void paintingIsSentOnce() {
        NpcDefinition npc = new NpcDefinition(NamespacedId.of("storynpcs:painted"), "Painted");
        NpcEditSession session = new NpcEditSession(npc, 1, EditorCatalog.EMPTY);
        int[] gray = new int[64 * 64];
        java.util.Arrays.fill(gray, 0xFF808080);
        session.openPainting(new com.storynpcs.editor.skin.SkinCanvas(64, 64, gray), false);
        assertFalse(session.isDirty(), "looking at the skin changes nothing");
        assertEquals(0, session.submit().skin().length);

        session.painted();
        assertTrue(session.isDirty());
        assertEquals("storynpcs:painted", npc.getDisplay().getSkinPainted());
        npc.getDisplay().setSkinSource(com.storynpcs.domain.npc.NpcDisplay.SkinSource.TEXTURE);
        assertEquals(0, session.submit().skin().length, "another skin was chosen afterwards");
        npc.getDisplay().setSkinSource(com.storynpcs.domain.npc.NpcDisplay.SkinSource.PAINTED);

        var failed = session.submit();
        assertTrue(failed.skin().length > 0);
        session.onResult(failed.requestId(), false, 1);
        var save = session.submit();
        assertTrue(save.skin().length > 0, "it was refused, so it is sent again");
        session.onResult(save.requestId(), true, 2);
        assertFalse(session.isDirty());
        npc.getDisplay().setTitle("Baker");
        assertEquals(0, session.submit().skin().length);
    }

    @Test
    void anotherSkinSourceSurvivesSavingWhileThePaintingIsRemembered() throws Exception {
        for (var source : com.storynpcs.domain.npc.NpcDisplay.SkinSource.values()) {
            NpcDefinition npc = new NpcDefinition();
            npc.setId(com.storynpcs.domain.common.NamespacedId.of("storynpcs:guard"));
            npc.getDisplay().setSkinPlayer("Somebody");
            npc.getDisplay().setSkinUrl("https://example.com/skin.png");
            npc.getDisplay().setSkinPainted("storynpcs:guard");
            npc.getDisplay().setSkinSource(source);
            NpcDefinition read = com.storynpcs.domain.npc.NpcDefinitionSerde.fromJson(
                    com.storynpcs.domain.npc.NpcDefinitionSerde.toJson(npc)).orElseThrow();
            assertEquals(source, read.getDisplay().getSkinSource());
            assertEquals("storynpcs:guard", read.getDisplay().getSkinPainted());
        }
    }
}
