package com.storynpcs.lite.editor;

import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dialogue.DialogueGraphSerde;
import com.storynpcs.editor.DialogueEditorScreenModel;
import com.storynpcs.editor.PayloadBoundRequestId;
import com.storynpcs.editor.VisualEdge;
import com.storynpcs.editor.VisualNode;
import com.storynpcs.editor.dialogue.DialogueForm;
import com.storynpcs.editor.dialogue.DialogueForm.Page;
import com.storynpcs.editor.dialogue.DialogueTryout;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.lite.window.Window;
import com.storynpcs.network.ClientboundDialogueEditorOpenPayload;
import com.storynpcs.network.ClientboundDialogueSaveResultPayload;
import com.storynpcs.network.ServerboundDialogueSavePayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;

/**
 * The conversation editor: a window with all lines of the NPC in the order of the talk, and one
 * for each line with the player's answers. "Try it" plays the conversation as players see it.
 */
final class DialogueEditor extends FormWindow {
    private static final String TEXT = KEY + "dialog.";
    private static final int MAX_LINES_WITHOUT_SEARCH = 12;
    private static final int MAX_INDENT = 6;

    private final DialogueEditorScreenModel model;
    private final DialogueForm form;
    private final PayloadBoundRequestId requestIds = new PayloadBoundRequestId();
    private final Runnable back;
    private long revision;
    private String search = "";
    private boolean onPage;

    private DialogueEditor(Desk desk, DialogueGraph graph, ClientboundDialogueEditorOpenPayload payload) {
        super(desk);
        back = desk.wayBack();
        revision = payload.revision();
        model = new DialogueEditorScreenModel(graph, changed -> {
            String json = DialogueGraphSerde.toJson(changed);
            desk.send(new ServerboundDialogueSavePayload(payload.dialogueId(), json, revision, requestIds.forPayload(json)));
        });
        form = new DialogueForm(model, EditorCatalog.fromJson(payload.catalogJson()));
    }

    static void open(Desk desk, ClientboundDialogueEditorOpenPayload payload) {
        DialogueGraph graph = DialogueGraphSerde.fromJson(payload.graphJson()).orElseThrow();
        desk.dialogue = new DialogueEditor(desk, graph, payload);
        desk.dialogue.tellNpc();
        desk.dialogue.overview();
    }

    /** The NPC editor shows conversations by name, also one that was just made. */
    private void tellNpc() {
        if (desk.npc != null) desk.npc.session().form().knowDialogue(model.getDialogueId().toString(), model.getTitle());
    }

    void onResult(ClientboundDialogueSaveResultPayload result) {
        if (!requestIds.matchesCurrent(result.requestId())) return;
        model.onSaveResult(result.success());
        // The server echoes the current revision on rejection too, so the next try can succeed.
        revision = Math.max(0L, result.revision());
        requestIds.acknowledge(result.requestId());
        if (result.success()) tellNpc();
        saved(result.success(), result.message());
    }

    // ---- all lines ----

    private void overview() {
        onPage = false;
        Window window = new Window(desk.player, title());
        sayStatus(window);
        List<DialogueForm.OutlineRow> lines = form.outline(search);
        window.button(saveLabel(), () -> {
            save();
            show();
        });
        window.button(Component.translatable(TEXT + "try"), () -> tryFrom(model.getLayout().getNodes()
                .get(model.getLayout().getEntryNodeId())));
        window.button(Component.translatable(TEXT + "settings"), Component.translatable(TEXT + "settings.hint"),
                answer -> open(Page.SETTINGS));
        if (model.canUndo()) window.button(Component.translatable(TEXT + "undo"), () -> restore(form.undo()));
        if (model.canRedo()) window.button(Component.translatable(TEXT + "redo"), () -> restore(form.redo()));
        if (!search.isEmpty() || lines.size() > MAX_LINES_WITHOUT_SEARCH) {
            window.line("search", Component.translatable(KEY + "picker.search"), search, 64);
            window.button(Component.translatable(KEY + "picker.search"), null, answer -> {
                search = answer.getText("search");
                overview();
            });
        }
        for (DialogueForm.OutlineRow line : lines) {
            window.button(lineLabel(line), () -> open(new Page(model.getLayout().getNodes().get(line.lineId()), null)));
        }
        window.exit(Component.translatable(KEY + "close"), super::close).open();
    }

    private void restore(boolean changed) { show(); }

    private static Component lineLabel(DialogueForm.OutlineRow line) {
        MutableComponent text = line.text().isEmpty() ? Component.translatable(TEXT + "empty")
                : Component.literal(shortened(line.text()));
        MutableComponent label = Component.literal("› ".repeat(Math.min(line.depth(), MAX_INDENT))).append(text);
        return !line.reached() || line.text().isEmpty() ? label.withStyle(ChatFormatting.YELLOW) : label;
    }

    private void open(Page page) {
        form.open(page);
        onPage = true;
        show();
    }

    // ---- one line, answer, or the conversation itself ----

    @Override Component title() { return Component.literal(model.getTitle()); }
    @Override FormInput input() { return form; }
    @Override EditorCatalog catalog() { return form.catalog(); }
    @Override List<FormField> rows(boolean all) { return form.fields(all); }
    @Override boolean isDirty() { return model.hasUnsavedChanges(); }
    @Override Component closeLabel() { return Component.translatable("gui.storynpcs.lite.all_lines"); }

    @Override void show() {
        if (onPage) super.show();
        else overview();
    }

    @Override void close() {
        if (onPage) overview();
        else super.close();
    }

    @Override void closed() {
        desk.dialogue = null;
        back.run();
    }

    @Override void buttons(Window window, Buttons add) {
        if (form.page().line() != null) {
            add.add(Component.translatable(TEXT + "try"), null, () -> tryFrom(form.page().line()));
        }
        if (model.canUndo()) add.add(Component.translatable(TEXT + "undo"), null, () -> restore(form.undo()));
        if (model.canRedo()) add.add(Component.translatable(TEXT + "redo"), null, () -> restore(form.redo()));
    }

    @Override void save() {
        List<DialogueForm.Problem> problems = form.problems();
        if (!problems.isEmpty()) {
            DialogueForm.Problem first = problems.getFirst();
            form.open(first.page());
            onPage = true;
            sayProblem(first.field(), first.text(), problems.size());
            return;
        }
        model.save();
    }

    @Override void act(FormField.Action action) {
        switch (action) {
            case COPY -> new Window(desk.player, Component.translatable(TEXT + "copy"))
                    .copy(Component.translatable(TEXT + "copy"), model.exportJson())
                    .exit(Component.translatable(KEY + "back"), this::show).open();
            case PASTE -> askPaste();
            default -> show();
        }
    }

    private void askPaste() {
        new Window(desk.player, Component.translatable(TEXT + "paste"))
                .lines("text", Component.translatable("gui.storynpcs.lite.paste_here"), "", 30_000)
                .button(Component.translatable(TEXT + "paste"), null, answer -> {
                    boolean pasted = form.paste(answer.getText("text"));
                    if (pasted) say(Component.translatable(TEXT + "pasted"), ChatFormatting.GREEN);
                    else say(Component.translatable("gui.storynpcs.lite.not_pasted"), ChatFormatting.RED);
                    show();
                })
                .exit(Component.translatable(KEY + "back"), this::show).open();
    }

    // ---- trying it ----

    private void tryFrom(VisualNode line) {
        if (line == null) show();
        else tryOn(new DialogueTryout(form, line));
    }

    private void tryOn(DialogueTryout tryout) {
        VisualNode line = tryout.line();
        if (line == null) {
            say(Component.translatable(TEXT + "try_ended"), ChatFormatting.GREEN);
            show();
            return;
        }
        Window window = new Window(desk.player, Component.literal(line.getSpeaker().isBlank() ? model.getTitle() : line.getSpeaker()))
                .say(Component.translatable(TEXT + "trying").withStyle(ChatFormatting.YELLOW))
                .say(Component.literal(line.getText()));
        List<DialogueTryout.Choice> answers = tryout.choices();
        for (int i = 0; i < answers.size(); i++) {
            int index = i;
            FormText note = tryout.note(answers.get(i));
            Component label = Component.literal(answers.get(i).answer().getText());
            // An answer with a skill check is there twice, and buttons have to tell at first sight which is which.
            if (answers.get(i).answer().getCheck() != null) {
                label = Component.empty().append(label).append(Component.literal(answers.get(i).fails() ? " ✘" : " ✔")
                        .withStyle(answers.get(i).fails() ? ChatFormatting.RED : ChatFormatting.GREEN));
            }
            window.button(label, note == null ? null : Lists.text(note), answer -> {
                tryout.choose(index);
                tryOn(tryout);
            });
        }
        window.exit(Component.translatable(KEY + "back"), this::show).open();
    }
}
