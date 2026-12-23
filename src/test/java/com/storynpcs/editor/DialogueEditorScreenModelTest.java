package com.storynpcs.editor;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dialogue.DialogueEdge;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dialogue.DialogueNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DialogueEditorScreenModelTest {

    /** "a" asks, "go" leads to "b"; the answer starts a quest and is for operators only. */
    private static DialogueGraph graph() {
        var graph = new DialogueGraph(NamespacedId.of("storynpcs:elder_talk"), "Elder Conversation", "a");
        var a = new DialogueNode("a", "Hello traveler.");
        var go = new DialogueEdge("Go on", "b");
        go.setOnceOnly(true);
        go.setTextKey("storynpcs:dlg.go");
        go.getConditions().add(new DialogueCondition(DialogueCondition.Type.HAS_PERMISSION, "2", "==", ""));
        go.getActions().add(new DialogueAction(DialogueAction.Type.START_QUEST, "storynpcs:wolves", ""));
        a.addOption(go);
        graph.addNode(a);
        var b = new DialogueNode("b", "Fine.");
        b.setSpeaker("Mara");
        b.setSound("minecraft:entity.villager.yes");
        b.addOption(new DialogueEdge("Back", "a"));
        graph.addNode(b);
        graph.setTitleKey("storynpcs:dlg.title");
        graph.getAvailability().add(new DialogueCondition(DialogueCondition.Type.TIME_OF_DAY, "DAY", "==", ""));
        return graph;
    }

    private final List<DialogueGraph> sent = new ArrayList<>();
    private final DialogueEditorScreenModel model = new DialogueEditorScreenModel(graph(), sent::add);

    private VisualNode line(String id) { return model.getLayout().getNodes().get(id); }
    private void type(String id, String text) { model.edit("text:" + id, () -> line(id).setText(text)); }

    @Test
    @DisplayName("DialogueEditorScreenModel initializes from DialogueGraph and tracks status")
    void testModelInitialization() {
        assertEquals(NamespacedId.of("storynpcs:elder_talk"), model.getDialogueId());
        assertEquals("Elder Conversation", model.getTitle());
        assertEquals(2, model.getLayout().getNodes().size());
        assertEquals("a", model.getEditorState().getSelectedNodeId(), "opens at the first line");
        assertFalse(model.hasUnsavedChanges());
        assertFalse(model.canUndo());
    }

    @Test
    @DisplayName("The first line of an empty conversation is where it starts; ids stay free")
    void addsLines() {
        var empty = new DialogueEditorScreenModel(null, null);
        VisualNode first = empty.addLine(0, 0);
        VisualNode second = empty.addLine(0, 0);
        assertTrue(first.isEntryNode());
        assertFalse(second.isEntryNode());
        assertNotEquals(first.getId(), second.getId());
        empty.removeLine(second.getId());
        empty.renameLine(first, "line_2");
        assertEquals(2, List.of(empty.addLine(0, 0), first).stream().map(VisualNode::getId).distinct().count());
    }

    @Test
    @DisplayName("Entry node deletion is blocked with a clear status; non-entry nodes delete normally")
    void testEntryNodeDeletionBlocked() {
        assertFalse(model.removeLine("a"));
        assertTrue(model.removeLine("b"));
        assertTrue(model.getLayout().getEdges().isEmpty(), "answers from and to the line go with it");
        assertEquals("a", model.getEditorState().getSelectedNodeId());
        assertTrue(model.undo());
        assertEquals(2, model.getLayout().getEdges().size());
        assertEquals("Mara", line("b").getSpeaker());
    }

    @Test
    @DisplayName("Undo/redo restores prior layout states; coalesced field edits collapse to one step")
    void testUndoRedo() {
        type("a", "H");
        type("a", "Hi");
        type("b", "Ok");
        assertTrue(model.undo());
        assertEquals("Fine.", line("b").getText());
        assertEquals("Hi", line("a").getText());
        assertTrue(model.undo());
        assertEquals("Hello traveler.", line("a").getText());
        assertFalse(model.undo());
        assertTrue(model.redo());
        assertTrue(model.redo());
        assertEquals("Ok", line("b").getText());
        assertFalse(model.redo());
    }

    @Test
    @DisplayName("Undo puts a line that was moved on the map back, and leaves the last edit alone")
    void undoCoversMovedLines() {
        type("a", "Hi");
        double x = line("a").getX();
        model.rememberPositions();
        line("a").setX(x + 50);
        assertTrue(model.undo());
        assertEquals(x, line("a").getX());
        assertEquals("Hi", line("a").getText());
    }

    @Test
    @DisplayName("Undo covers the name of the conversation too")
    void undoCoversTheTitle() {
        model.edit("title", () -> model.getLayout().setTitle("New name"));
        assertEquals("New name", model.exportGraph().getTitle());
        model.undo();
        assertEquals("Elder Conversation", model.getTitle());
    }

    @Test
    @DisplayName("Redo survives an undo and is cleared by a fresh mutation")
    void testRedoLifecycle() {
        type("a", "Hi");
        model.undo();
        assertTrue(model.canRedo());
        model.edit(null, () -> { });
        assertTrue(model.canRedo(), "a click that changes nothing is no change");
        type("b", "Ok");
        assertFalse(model.canRedo());
    }

    @Test
    @DisplayName("A change that is refused or changes nothing leaves no undo step and nothing to save")
    void failedEditsLeaveNoTrace() {
        assertThrows(IllegalArgumentException.class, () -> model.edit(null, () -> {
            throw new IllegalArgumentException("no");
        }));
        model.edit("x", () -> model.getEditorState().setSelectedNodeId("b"));
        assertFalse(model.canUndo());
        assertFalse(model.hasUnsavedChanges());
    }

    @Test
    @DisplayName("Undo snapshots are deep copies - post-snapshot mutation of live lists cannot corrupt them")
    void testUndoSnapshotIsolation() {
        type("a", "Hi");
        var live = model.getLayout().getEdges().get(0);
        live.getConditions().get(0).setTarget("4");
        live.getActions().clear();
        model.undo();
        var restored = model.getLayout().getEdges().get(0);
        assertEquals("2", restored.getConditions().get(0).getTarget());
        assertEquals("storynpcs:wolves", restored.getActions().get(0).getTarget());
    }

    @Test
    @DisplayName("Search finds a line by anything in it or in its answers")
    void testSearch() {
        assertEquals(Set.of("a"), model.search("TRAVELER"));
        assertEquals(Set.of("a"), model.search("wolves"));
        assertEquals(Set.of("b"), model.search("mara"));
        assertEquals(Set.of("a", "b"), model.search(" "));
        assertEquals(Set.of(), model.search("dragon"));
    }

    @Test
    @DisplayName("Renaming a node remaps edges, entry id, and selection; collisions are refused")
    void testRenameSelectedNode() {
        model.renameLine(line("a"), "start");
        assertEquals("start", model.getLayout().getEntryNodeId());
        assertEquals("start", model.getEditorState().getSelectedNodeId());
        assertEquals(List.of("start", "b"), List.copyOf(model.getLayout().getNodes().keySet()), "keeps its place");
        assertEquals("start", model.getLayout().getEdges().get(0).getSourceNodeId());
        assertEquals("start", model.getLayout().getEdges().get(1).getTargetNodeId());
        assertTrue(model.validate().stream().noneMatch(d -> d.code().contains("DANGLING")));
        model.getLayout().renameNodeId("start", "b");
        assertNotNull(line("start"));
    }

    @Test
    @DisplayName("validate() runs the server validator - a dangling edge reports a diagnostic")
    void testValidate() {
        model.getLayout().getEdges().get(0).setTargetNodeId("nowhere");
        var dangling = model.validate().stream().filter(d -> d.code().equals("DIALOGUE_DANGLING_EDGE")).findFirst();
        assertEquals("a", DialogueEditorScreenModel.referencedNodeId(dangling.orElseThrow()));
    }

    @Test
    @DisplayName("Export/import round-trips every authored field; bad JSON leaves the graph untouched")
    void testImportExportRoundTrip() {
        var copy = new DialogueEditorScreenModel(null, null);
        assertTrue(copy.importJson(model.exportJson()));
        assertEquals("Elder Conversation", copy.getTitle());
        assertEquals("storynpcs:new_dialogue", copy.getDialogueId().toString(), "keeps the id it is saved under");
        assertEquals(model.exportJson().replace("elder_talk", "new_dialogue"), copy.exportJson());
        assertTrue(copy.undo());
        assertTrue(copy.getLayout().getNodes().isEmpty());

        assertFalse(model.importJson("not a dialogue graph"));
        assertFalse(model.importJson("{}"));
        assertFalse(model.hasUnsavedChanges());
        assertEquals(2, model.getLayout().getNodes().size());
    }

    @Test
    @DisplayName("Saving graph invokes callback, exports valid DialogueGraph, and clears dirty flag")
    void testSaveWorkflow() {
        type("a", "Hi");
        model.save();
        assertTrue(model.isSaving());
        assertTrue(model.hasUnsavedChanges(), "only the server's answer settles it");
        assertEquals("Hi", sent.get(0).getNode("a").orElseThrow().getText());
        model.onSaveResult(false);
        assertTrue(model.hasUnsavedChanges());
        assertFalse(model.isSaving());

        model.save();
        model.onSaveResult(true);
        assertFalse(model.hasUnsavedChanges());
    }

    @Test
    @DisplayName("What is typed while a save is on its way is still unsaved")
    void typingDuringASave() {
        type("a", "Hi");
        model.save();
        type("a", "Hi there");
        model.onSaveResult(true);
        assertTrue(model.hasUnsavedChanges());
        assertTrue(model.undo());
        assertEquals("Hi", line("a").getText(), "undo goes back to what was saved");
    }
}
