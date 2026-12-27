package com.storynpcs.editor.dialogue;

import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.editor.VisualEdge;
import com.storynpcs.editor.VisualNode;
import com.storynpcs.editor.form.FormText;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Plays a conversation as it is in the editor, saved or not. Nothing is given,
 * started or run; every answer is offered, with a note on what it would do and
 * on what it depends. Nothing is rolled either: an answer with a skill check is
 * there twice, once for each way it can go.
 */
public final class DialogueTryout {

    /** @param fails whether this is what happens when the skill check of the answer goes wrong */
    public record Choice(VisualEdge answer, boolean fails) {}

    private final DialogueForm form;
    private final Set<VisualEdge> used = new HashSet<>();
    private VisualNode line;

    public DialogueTryout(DialogueForm form, VisualNode from) {
        this.form = form;
        this.line = from;
    }

    /** The line that is being said, or null when the conversation is over. */
    public VisualNode line() { return line; }

    public List<Choice> choices() {
        return line == null ? List.of() : form.layout().edgesFrom(line.getId()).stream()
                .filter(answer -> !answer.isOnceOnly() || !used.contains(answer))
                .flatMap(answer -> answer.getCheck() == null ? Stream.of(new Choice(answer, false))
                        : Stream.of(new Choice(answer, false), new Choice(answer, true))).toList();
    }

    /** What an answer would do in the world and when it is offered; null when there is nothing to tell. */
    public FormText note(Choice choice) {
        VisualEdge answer = choice.answer();
        List<FormText> parts = new ArrayList<>();
        if (answer.getCheck() != null) {
            parts.add(FormText.of(choice.fails() ? "dialog.try.fails" : "dialog.try.works",
                    DialogueWords.of(answer.getCheck(), form.catalog())));
        }
        if (choice.fails()) return parts.getFirst();
        for (DialogueAction action : answer.getActions()) {
            if (action.getType() != DialogueAction.Type.CLOSE_DIALOGUE) {
                parts.add(DialogueWords.of(action, form.catalog()));
            }
        }
        if (!answer.getConditions().isEmpty()) parts.add(DialogueWords.onlyIf(answer.getConditions(), form.catalog()));
        return DialogueWords.join(parts);
    }

    public void choose(int index) {
        Choice choice = choices().get(index);
        VisualEdge answer = choice.answer();
        used.add(answer);
        line = choice.fails() ? form.layout().getNodes().get(answer.failNodeId()) : answer.endsConversation() ? null : form.layout().getNodes().get(answer.getTargetNodeId());
    }
}
