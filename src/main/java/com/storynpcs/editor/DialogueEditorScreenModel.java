package com.storynpcs.editor;

import com.storynpcs.domain.common.DiagnosticError;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dialogue.DialogueGraphSerde;
import com.storynpcs.domain.dialogue.DialogueGraphValidator;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * One conversation being edited: its lines and answers, what is selected,
 * undo, and saving. The text view and the map both work on it.
 */
public class DialogueEditorScreenModel {

    private static final int MAX_HISTORY = 64;

    private record Snapshot(DialogueGraphLayout layout, String selectedNodeId, int selectedEdgeIndex) {}

    private final NamespacedId dialogueId;
    private final GraphEditorState editorState;
    private final Consumer<DialogueGraph> onSaveCallback;
    private final Deque<Snapshot> undoStack = new ArrayDeque<>();
    private final Deque<Snapshot> redoStack = new ArrayDeque<>();
    private String lastEditKey;
    private boolean editing;
    private boolean unsavedChanges;
    private String submitted;

    public DialogueEditorScreenModel(DialogueGraph graph, Consumer<DialogueGraph> onSaveCallback) {
        this.dialogueId = graph != null ? graph.getId() : NamespacedId.of("storynpcs:new_dialogue");
        this.onSaveCallback = onSaveCallback;
        this.editorState = new GraphEditorState(DialogueGraphLayout.fromDialogueGraph(graph));
        if (graph == null) getLayout().setTitle("New Dialogue");
        editorState.setSelectedNodeId(getLayout().getEntryNodeId());
    }

    public NamespacedId getDialogueId() { return dialogueId; }
    public String getTitle() { return getLayout().getTitle(); }
    public GraphEditorState getEditorState() { return editorState; }
    public DialogueGraphLayout getLayout() { return editorState.getLayout(); }
    public boolean hasUnsavedChanges() { return unsavedChanges; }

    // ---- changes and undo ----

    /**
     * Makes a change that can be undone. Changes in a row with the same key,
     * such as the keystrokes in one text box, are undone together; a null key
     * always stands alone. A change that fails or changes nothing leaves no trace.
     */
    public void edit(String key, Runnable change) {
        if (editing) {
            change.run();
            return;
        }
        boolean joins = key != null && key.equals(lastEditKey);
        Snapshot before = joins ? null : snapshot();
        String was = joins ? null : exportJson();
        editing = true;
        try {
            change.run();
        } finally {
            editing = false;
        }
        if (!joins) {
            if (exportJson().equals(was)) return;
            remember(before, key);
        }
        unsavedChanges = true;
    }

    /** Call before a line is moved on the map: undo brings it back, but there is nothing new to save. */
    public void rememberPositions() { remember(snapshot(), null); }

    private void remember(Snapshot before, String key) {
        undoStack.push(before);
        while (undoStack.size() > MAX_HISTORY) undoStack.removeLast();
        redoStack.clear();
        lastEditKey = key;
    }

    private Snapshot snapshot() {
        return new Snapshot(getLayout().deepCopy(), editorState.getSelectedNodeId(), editorState.getSelectedEdgeIndex());
    }

    public boolean canUndo() { return !undoStack.isEmpty(); }
    public boolean canRedo() { return !redoStack.isEmpty(); }
    public boolean undo() { return restore(undoStack, redoStack); }
    public boolean redo() { return restore(redoStack, undoStack); }

    private boolean restore(Deque<Snapshot> from, Deque<Snapshot> to) {
        if (from.isEmpty()) return false;
        to.push(snapshot());
        Snapshot state = from.pop();
        editorState.replaceLayout(state.layout().deepCopy());
        if (state.selectedNodeId() != null && getLayout().getNodes().containsKey(state.selectedNodeId())) {
            editorState.setSelectedNodeId(state.selectedNodeId());
        } else {
            editorState.selectEdgeIndex(state.selectedEdgeIndex());
        }
        lastEditKey = null;
        unsavedChanges = true;
        return true;
    }

    // ---- lines ----

    /** Adds an empty line; the first one of a conversation is where it starts. */
    public VisualNode addLine(double x, double y) {
        int number = getLayout().getNodes().size() + 1;
        while (getLayout().getNodes().containsKey("line_" + number)) number++;
        VisualNode line = new VisualNode("line_" + number, "", x, y);
        edit(null, () -> {
            getLayout().addNode(line);
            if (getLayout().getEntryNodeId() == null) getLayout().setEntryNodeId(line.getId());
        });
        return line;
    }

    /**
     * Removes a line together with the answers that lead to it. The first line
     * stays: another one has to become the first before it can go.
     */
    public boolean removeLine(String lineId) {
        VisualNode line = getLayout().getNodes().get(lineId);
        if (line == null || line.isEntryNode()) return false;
        edit(null, () -> {
            getLayout().removeNode(lineId);
            editorState.setSelectedNodeId(getLayout().getEntryNodeId());
        });
        return true;
    }

    /** Gives a line another id, everywhere it is used. The caller has checked that the id is free. */
    public void renameLine(VisualNode line, String id) {
        String old = line.getId();
        if (old.equals(id)) return;
        edit(null, () -> {
            getLayout().renameNodeId(old, id);
            for (VisualEdge edge : getLayout().getEdges()) {
                if (old.equals(edge.getSourceNodeId())) edge.setSourceNodeId(id);
                if (old.equals(edge.getTargetNodeId())) edge.setTargetNodeId(id);
                if (old.equals(edge.failNodeId())) edge.getCheck().setFailNodeId(id);
            }
            if (Objects.equals(getLayout().getEntryNodeId(), old)) getLayout().setEntryNodeId(id);
            if (Objects.equals(editorState.getSelectedNodeId(), old)) editorState.setSelectedNodeId(id);
        });
    }

    /**
     * The lines that contain a text, in themselves or in one of their answers:
     * what is said, ids, speakers, sounds, conditions and actions.
     */
    public Set<String> search(String query) {
        String wanted = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        Set<String> found = new LinkedHashSet<>();
        for (VisualNode line : getLayout().getNodes().values()) {
            StringBuilder text = new StringBuilder(String.join(" ", line.getId(), line.getText(), line.getSpeaker(),
                    line.getSound(), line.getTextKey()));
            for (VisualEdge answer : getLayout().edgesFrom(line.getId())) {
                text.append(' ').append(answer.getText()).append(' ').append(answer.getTextKey());
                if (answer.getCheck() != null) text.append(' ').append(answer.getCheck().getId());
                for (DialogueCondition c : answer.getConditions()) {
                    text.append(' ').append(c.getType()).append(' ').append(c.getTarget()).append(' ').append(c.getValue());
                }
                for (DialogueAction a : answer.getActions()) {
                    text.append(' ').append(a.getType()).append(' ').append(a.getTarget()).append(' ').append(a.getValue());
                }
            }
            if (text.toString().toLowerCase(Locale.ROOT).contains(wanted)) found.add(line.getId());
        }
        return found;
    }

    // ---- checking, files, saving ----

    /** Runs the same {@link DialogueGraphValidator} as the server does on saving. */
    public List<DiagnosticError> validate() {
        return new DialogueGraphValidator().validate(exportGraph()).getDiagnostics();
    }

    /** The line that a message of the validator is about, or null. */
    public static String referencedNodeId(DiagnosticError diagnostic) {
        if (diagnostic == null || diagnostic.message() == null) return null;
        var matcher = java.util.regex.Pattern.compile("node '([^']+)'").matcher(diagnostic.message());
        return matcher.find() ? matcher.group(1) : null;
    }

    public DialogueGraph exportGraph() { return getLayout().toDialogueGraph(dialogueId, getTitle()); }

    public String exportJson() { return DialogueGraphSerde.toJson(exportGraph()); }

    /** Takes over a whole conversation from its text form; anything else changes nothing. */
    public boolean importJson(String json) {
        var graph = DialogueGraphSerde.fromJson(json);
        if (graph.isEmpty() || graph.get().getNodes() == null || graph.get().getNodes().isEmpty()) return false;
        edit(null, () -> {
            String title = getTitle();
            editorState.replaceLayout(DialogueGraphLayout.fromDialogueGraph(graph.get()));
            if (getTitle().isBlank()) getLayout().setTitle(title);
            editorState.setSelectedNodeId(getLayout().getEntryNodeId());
        });
        return true;
    }

    /** Hands the conversation to the server; {@link #onSaveResult} gets its answer. */
    public void save() {
        submitted = exportJson();
        lastEditKey = null;
        if (onSaveCallback != null) onSaveCallback.accept(exportGraph());
    }

    public boolean isSaving() { return submitted != null; }

    /** What was typed while the save was on its way is still unsaved. */
    public void onSaveResult(boolean success) {
        if (success) unsavedChanges = submitted != null && !exportJson().equals(submitted);
        submitted = null;
    }
}
