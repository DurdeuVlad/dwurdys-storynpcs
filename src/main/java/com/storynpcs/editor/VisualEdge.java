package com.storynpcs.editor;

import com.storynpcs.domain.check.DialogueCheck;
import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.domain.dialogue.DialogueCondition;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Visual representation of a dialogue edge in the GUI editor.
 * Two edges are never equal, since a line may have two answers that read the same.
 * Stores all domain fields so Save does not erase conditions, actions, or onceOnly flags (VULN-44 fix).
 */
public class VisualEdge {
    private String sourceNodeId;
    private String targetNodeId;
    private String text;
    private boolean cyclic;

    // Preserved domain fields — VULN-44: previously stripped on every GUI save
    private boolean onceOnly = false;
    private String textKey = "";
    private List<DialogueCondition> conditions = new ArrayList<>();
    private List<DialogueAction> actions = new ArrayList<>();
    /** Null when no roll decides on this answer. */
    private DialogueCheck check;

    public VisualEdge() {}

    public VisualEdge(String sourceNodeId, String targetNodeId, String text) {
        this.sourceNodeId = sourceNodeId;
        this.targetNodeId = targetNodeId;
        this.text = text != null ? text : "";
    }

    public String getSourceNodeId() { return sourceNodeId; }
    public void setSourceNodeId(String sourceNodeId) { this.sourceNodeId = sourceNodeId; }

    public String getTargetNodeId() { return targetNodeId; }
    public void setTargetNodeId(String targetNodeId) { this.targetNodeId = targetNodeId; }

    public String getText() { return text; }
    public void setText(String text) { this.text = text; }

    public boolean isCyclic() { return cyclic; }
    public void setCyclic(boolean cyclic) { this.cyclic = cyclic; }

    public boolean isOnceOnly() { return onceOnly; }
    public void setOnceOnly(boolean onceOnly) { this.onceOnly = onceOnly; }

    public String getTextKey() { return textKey; }
    public void setTextKey(String textKey) { this.textKey = textKey != null ? textKey : ""; }

    /** Whether this conversation is over when a player picks this, also when another one takes its place. */
    public boolean endsConversation() {
        return actions.stream().anyMatch(a -> a != null && a.getType() == DialogueAction.Type.CLOSE_DIALOGUE)
                || opened() != null;
    }

    /** The action that goes on with another conversation, or null. */
    public DialogueAction opened() {
        return actions.stream().filter(a -> a != null && a.getType() == DialogueAction.Type.OPEN_DIALOGUE)
                .findFirst().orElse(null);
    }

    public DialogueCheck getCheck() { return check; }
    public void setCheck(DialogueCheck check) { this.check = check; }

    /** The line after a failed skill check, or null. */
    public String failNodeId() { return check == null ? null : check.getFailNodeId(); }

    /** Every line that can follow. */
    public List<String> nextLines() {
        return Stream.of(targetNodeId, failNodeId()).filter(id -> id != null && !id.isBlank()).distinct().toList();
    }

    public List<DialogueCondition> getConditions() { return conditions; }
    public void setConditions(List<DialogueCondition> conditions) {
        this.conditions = conditions != null ? conditions : new ArrayList<>();
    }

    public List<DialogueAction> getActions() { return actions; }
    public void setActions(List<DialogueAction> actions) {
        this.actions = actions != null ? actions : new ArrayList<>();
    }
}
