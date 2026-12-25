package com.storynpcs.client.gui;

import com.storynpcs.client.ui.UiCompat;
import com.storynpcs.client.model.DialogueScreenModel;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.editor.VisualEdge;
import com.storynpcs.editor.VisualNode;
import com.storynpcs.editor.dialogue.DialogueForm;
import com.storynpcs.editor.dialogue.DialogueTryout;
import com.storynpcs.editor.form.FormText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Plays the conversation in the editor on the players' own screen; the server is not involved. */
final class DialogueTryScreen extends DialogueScreen implements ChildScreen {

    private final DialogueEditorScreen editor;

    private DialogueTryScreen(DialogueEditorScreen editor, DialogueScreenModel model) {
        super(model, new UUID(0L, 0L), nearestNpc());
        this.editor = editor;
    }

    static void start(DialogueEditorScreen editor, DialogueForm form, VisualNode from) {
        show(editor, form, new DialogueTryout(form, from));
    }

    private static void show(DialogueEditorScreen editor, DialogueForm form, DialogueTryout tryout) {
        VisualNode line = tryout.line();
        if (line == null) {
            editor.tryEnded();
            return;
        }
        List<String> options = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        for (VisualEdge answer : tryout.answers()) {
            FormText note = tryout.note(answer);
            options.add(answer.getText());
            notes.add(note == null ? "" : PickLists.text(note).getString());
        }
        DialogueScreenModel model = new DialogueScreenModel(form.model().getDialogueId().toString(), line.getId(),
                line.getText(), line.getSound(), options, options.isEmpty(), index -> {
                    tryout.choose(index);
                    show(editor, form, tryout);
                }, line.getSpeaker().isBlank() ? form.model().getTitle() : line.getSpeaker(), notes, List.of());
        Minecraft.getInstance().setScreen(new DialogueTryScreen(editor, model));
    }

    @Override
    public Screen parent() { return editor; }

    @Override
    protected void initContent() {
        super.initContent();
        setStatus(Component.translatable("gui.storynpcs.npc_form.dialog.trying").withStyle(UiCompat.color(UiTheme.WARNING)));
    }

    @Override
    public void onClose() { minecraft.setScreen(editor); }
}
