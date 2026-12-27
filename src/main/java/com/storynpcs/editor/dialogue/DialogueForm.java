package com.storynpcs.editor.dialogue;

import com.storynpcs.domain.check.DialogueCheck;
import com.storynpcs.domain.common.DiagnosticError;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.editor.DialogueEditorScreenModel;
import com.storynpcs.editor.DialogueGraphLayout;
import com.storynpcs.editor.VisualEdge;
import com.storynpcs.editor.VisualNode;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.form.FormText;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The conversation editor without its screen. A conversation is written like a
 * script: a page per line of the NPC with the player's answers below it, a
 * page per answer for what else it does, and one for the conversation itself.
 * Every change goes through the model, so all of it can be undone.
 */
public final class DialogueForm extends FormInput {

    /** Values of the "Then" row, beside {@link #LINE} followed by the id of a line. */
    static final String NEW = "new";
    static final String END = "end";
    static final String OTHER = "other";
    static final String LINE = "line:";

    /** What the form shows: a line, one of its answers, or with neither the conversation itself. */
    public record Page(VisualNode line, VisualEdge answer) {
        public static final Page SETTINGS = new Page(null, null);
    }

    /** One line in the list of all lines, indented by how deep in the conversation it comes. */
    public record OutlineRow(String lineId, int depth, String text, boolean reached) {}

    /** Something that keeps the conversation from being saved. */
    public record Problem(Page page, FormField field, FormText text) {}

    private final DialogueEditorScreenModel model;
    private final EditorCatalog catalog;

    public DialogueForm(DialogueEditorScreenModel model, EditorCatalog catalog) {
        this.model = model;
        this.catalog = catalog == null ? EditorCatalog.EMPTY : catalog;
    }

    public DialogueEditorScreenModel model() { return model; }
    public EditorCatalog catalog() { return catalog; }
    DialogueGraphLayout layout() { return model.getLayout(); }

    @Override
    protected void write(FormField field, String text) { model.edit(field.id(), () -> field.write(text)); }

    @Override
    public void run(Runnable change) { model.edit(null, change); }

    // ---- pages ----

    public Page page() {
        VisualEdge answer = model.getEditorState().getSelectedEdge();
        if (answer != null) return new Page(layout().getNodes().get(answer.getSourceNodeId()), answer);
        String line = model.getEditorState().getSelectedNodeId();
        return line == null || !layout().getNodes().containsKey(line) ? Page.SETTINGS
                : new Page(layout().getNodes().get(line), null);
    }

    public void open(Page page) {
        if (page.answer() != null) model.getEditorState().setSelectedEdge(page.answer());
        else model.getEditorState().setSelectedNodeId(page.line() == null ? null : page.line().getId());
    }

    public void openLine(String lineId) { model.getEditorState().setSelectedNodeId(lineId); }

    public List<FormField> fields(boolean all) { return fields(page(), all); }

    List<FormField> fields(Page page, boolean all) {
        List<FormField> rows = new DialogueRows(this).build(page);
        return all ? rows : rows.stream().filter(row -> !row.isAdvanced()).toList();
    }

    public boolean undo() { return restored(model.undo()); }
    public boolean redo() { return restored(model.redo()); }

    /** @return whether the text was a conversation and has replaced this one */
    public boolean paste(String json) { return restored(model.importJson(json)); }

    private boolean restored(boolean changed) {
        if (changed) forget("");
        return changed;
    }

    /** The lines in the order of the conversation, then those that nothing leads to. */
    public List<OutlineRow> outline(String search) {
        Set<String> found = search == null || search.isBlank() ? layout().getNodes().keySet() : model.search(search);
        List<OutlineRow> rows = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        record Step(String line, int depth) {}
        Deque<Step> next = new ArrayDeque<>();
        if (layout().getEntryNodeId() != null) next.push(new Step(layout().getEntryNodeId(), 0));
        while (!next.isEmpty()) {
            Step step = next.pop();
            VisualNode line = layout().getNodes().get(step.line());
            if (line == null || !seen.add(step.line())) continue;
            if (found.contains(step.line())) rows.add(new OutlineRow(step.line(), step.depth(), snippet(line), true));
            List<VisualEdge> answers = layout().edgesFrom(step.line());
            for (int i = answers.size() - 1; i >= 0; i--) {
                if (answers.get(i).failNodeId() != null) next.push(new Step(answers.get(i).failNodeId(), step.depth() + 1));
                next.push(new Step(answers.get(i).getTargetNodeId(), step.depth() + 1));
            }
        }
        for (VisualNode line : layout().getNodes().values()) {
            if (!seen.contains(line.getId()) && found.contains(line.getId())) {
                rows.add(new OutlineRow(line.getId(), 0, snippet(line), false));
            }
        }
        return rows;
    }

    /** The beginning of a line on one row; empty when nothing is written yet. */
    static String snippet(VisualNode line) {
        String text = line.getText() == null ? "" : line.getText().replaceAll("\\s+", " ").trim();
        return text.length() > 80 ? text.substring(0, 80) : text;
    }

    /** Opens a page to write on it: an empty text already has the cursor in it. */
    public void write(Page page) {
        open(page);
        if (page.answer() != null && page.answer().getText().isBlank()) focusOn(answerId(page.answer()) + ".text");
        if (page.answer() == null && page.line() != null && page.line().getText().isBlank()) {
            focusOn(lineId(page.line()) + ".text");
        }
    }

    // ---- changes ----

    /** A new answer ends the conversation until the author says what comes next, so it can always be saved. */
    void addAnswer(VisualNode line) {
        VisualEdge answer = new VisualEdge(line.getId(), line.getId(), "");
        end(answer);
        layout().addEdge(answer);
        focusOn(answerId(answer) + ".text");
    }

    void removeAnswer(VisualEdge answer) {
        layout().removeEdge(answer);
        openLine(answer.getSourceNodeId());
        forget("answer.");
    }

    void moveUp(VisualEdge answer) {
        layout().moveEdgeUp(answer);
        open(new Page(null, answer));
        forget("answer.");
    }

    void removeLine(VisualNode line) {
        model.removeLine(line.getId());
        forget("");
    }

    /** Takes out what is selected on the map; the first line stays. */
    public void removeSelected() {
        Page page = page();
        if (page.answer() != null) run(() -> removeAnswer(page.answer()));
        else if (page.line() != null) removeLine(page.line());
    }

    /** What happens after an answer: {@link #NEW}, {@link #END}, {@link #OTHER}, or {@link #LINE} and an id. */
    void setNext(VisualEdge answer, String next) {
        switch (next) {
            case END -> end(answer);
            case OTHER -> {
                if (answer.opened() == null) leave(answer, DialogueAction.Type.OPEN_DIALOGUE);
            }
            case NEW -> openLine(newLineAfter(answer).getId());
            default -> leadTo(answer, next.substring(LINE.length()));
        }
    }

    String next(VisualEdge answer) {
        if (answer.opened() != null) return OTHER;
        if (answer.endsConversation()) return END;
        return layout().getNodes().containsKey(answer.getTargetNodeId()) ? LINE + answer.getTargetNodeId() : "";
    }

    private void end(VisualEdge answer) {
        if (!answer.endsConversation() || answer.opened() != null) leave(answer, DialogueAction.Type.CLOSE_DIALOGUE);
    }

    /** Leaving has to be the last thing an answer does: opening a shop needs the conversation. */
    private void leave(VisualEdge answer, DialogueAction.Type how) {
        answer.getActions().removeIf(DialogueForm::leaves);
        answer.getActions().add(new DialogueAction(how, "", ""));
        answer.setTargetNodeId(answer.getSourceNodeId());
        layout().recalculateCycles();
    }

    /** Said by the "Then" row, not by a row of its own. */
    static boolean leaves(DialogueAction action) {
        return action != null && (action.getType() == DialogueAction.Type.CLOSE_DIALOGUE
                || action.getType() == DialogueAction.Type.OPEN_DIALOGUE);
    }

    public void leadTo(VisualEdge answer, String lineId) {
        answer.getActions().removeIf(DialogueForm::leaves);
        answer.setTargetNodeId(lineId);
        layout().recalculateCycles();
    }

    // ---- skill checks ----

    /** @param checkId blank for an answer that always works */
    void setCheck(VisualEdge answer, NamespacedId checkId) {
        if (checkId == null) answer.setCheck(null);
        else if (answer.getCheck() == null) answer.setCheck(new DialogueCheck(checkId, DialogueCheck.DEFAULT_DIFFICULTY, ""));
        else answer.getCheck().setId(checkId);
        layout().recalculateCycles();
    }

    /** What follows a failed check: {@link #NEW}, or {@link #LINE} and an id. */
    void setFail(VisualEdge answer, String next) {
        String line = next.equals(NEW) ? newLineFrom(answer).getId() : next.substring(LINE.length());
        answer.getCheck().setFailNodeId(line);
        layout().recalculateCycles();
        if (next.equals(NEW)) openLine(line);
    }

    String fail(VisualEdge answer) {
        return layout().getNodes().containsKey(answer.failNodeId()) ? LINE + answer.failNodeId() : "";
    }

    private VisualNode newLineAfter(VisualEdge answer) {
        VisualNode line = newLineFrom(answer);
        leadTo(answer, line.getId());
        return line;
    }

    private VisualNode newLineFrom(VisualEdge answer) {
        VisualNode from = layout().getNodes().get(answer.getSourceNodeId());
        VisualNode line = model.addLine(0, 0);
        DialogueMap.placeAfter(layout(), from, line);
        focusOn(lineId(line) + ".text");
        return line;
    }

    /** Row ids follow the position, not the name, so a line keeps its rows while it is renamed. */
    String lineId(VisualNode line) { return "line." + List.copyOf(layout().getNodes().values()).indexOf(line); }

    String answerId(VisualEdge answer) { return "answer." + layout().getEdges().indexOf(answer); }

    // ---- saving ----

    /** Everything that keeps the conversation from being saved, in the order it is written. */
    public List<Problem> problems() {
        List<Page> pages = new ArrayList<>();
        pages.add(Page.SETTINGS);
        for (OutlineRow row : outline(null)) {
            VisualNode line = layout().getNodes().get(row.lineId());
            pages.add(new Page(line, null));
            for (VisualEdge answer : layout().edgesFrom(row.lineId())) pages.add(new Page(line, answer));
        }
        List<Problem> found = new ArrayList<>();
        Set<String> rows = new HashSet<>();
        for (Page page : pages) {
            for (FormField field : fields(page, true)) {
                FormText why = rows.add(field.id()) ? problemOf(field) : null;
                if (why != null) found.add(new Problem(page, field, why));
            }
        }
        if (found.isEmpty()) {
            for (DiagnosticError error : model.validate()) {
                if (error.severity() == DiagnosticError.Severity.ERROR) found.add(problemOf(error));
            }
        }
        return found;
    }

    private Problem problemOf(DiagnosticError error) {
        VisualNode line = layout().getNodes().get(DialogueEditorScreenModel.referencedNodeId(error));
        Page page = line == null ? Page.SETTINGS : new Page(line, null);
        FormField first = fields(page, true).stream().filter(FormField::holdsValue).findFirst().orElseThrow();
        return new Problem(page, first, error.code().equals("DIALOGUE_UNREACHABLE_NODE")
                ? FormText.of("dialog.error.unreached") : FormText.literal(error.message()));
    }
}
