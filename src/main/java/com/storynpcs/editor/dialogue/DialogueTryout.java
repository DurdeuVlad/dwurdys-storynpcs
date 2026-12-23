package com.storynpcs.editor.dialogue;

import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.editor.VisualEdge;
import com.storynpcs.editor.VisualNode;
import com.storynpcs.editor.form.FormText;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Plays a conversation as it is in the editor, saved or not. Nothing is given,
 * started or run; every answer is offered, with a note on what it would do and
 * on what it depends.
 */
public final class DialogueTryout {

    private final DialogueForm form;
    private final Set<VisualEdge> used = new HashSet<>();
    private VisualNode line;

    public DialogueTryout(DialogueForm form, VisualNode from) {
        this.form = form;
        this.line = from;
    }

    /** The line that is being said, or null when the conversation is over. */
    public VisualNode line() { return line; }

    public List<VisualEdge> answers() {
        return line == null ? List.of() : form.layout().edgesFrom(line.getId()).stream()
                .filter(answer -> !answer.isOnceOnly() || !used.contains(answer)).toList();
    }

    /** What an answer would do in the world and when it is offered; null when there is nothing to tell. */
    public FormText note(VisualEdge answer) {
        List<FormText> parts = new ArrayList<>();
        for (DialogueAction action : answer.getActions()) {
            if (action.getType() != DialogueAction.Type.CLOSE_DIALOGUE) {
                parts.add(DialogueWords.of(action, form.catalog()));
            }
        }
        if (!answer.getConditions().isEmpty()) parts.add(DialogueWords.onlyIf(answer.getConditions(), form.catalog()));
        return DialogueWords.join(parts);
    }

    public void choose(int index) {
        VisualEdge answer = answers().get(index);
        used.add(answer);
        line = answer.endsConversation() ? null : form.layout().getNodes().get(answer.getTargetNodeId());
    }
}
