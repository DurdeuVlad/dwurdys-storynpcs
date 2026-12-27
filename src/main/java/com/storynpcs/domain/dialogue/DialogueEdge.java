package com.storynpcs.domain.dialogue;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.check.DialogueCheck;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * A directed edge / choice leading from one dialogue node to another.
 */
public class DialogueEdge {
    @JsonProperty(required = true)
    private String text;

    @JsonProperty(required = true)
    private String targetNodeId;

    /** Optional localization key for the option label — blank means the literal {@link #text} is authoritative. */
    @JsonProperty
    private String textKey = "";

    @JsonProperty
    private boolean onceOnly = false;

    @JsonProperty
    private List<DialogueCondition> conditions = new ArrayList<>();

    @JsonProperty
    private List<DialogueAction> actions = new ArrayList<>();

    /** What the player has to be good at for this answer to work; null when it always works. */
    @JsonProperty
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private DialogueCheck check;

    public DialogueEdge() {}

    public DialogueEdge(String text, String targetNodeId) {
        this.text = text;
        this.targetNodeId = targetNodeId;
    }

    public String getText() { return text; }
    public void setText(String text) { this.text = text; }

    public String getTargetNodeId() { return targetNodeId; }
    public void setTargetNodeId(String targetNodeId) { this.targetNodeId = targetNodeId; }

    public String getTextKey() { return textKey; }
    public void setTextKey(String textKey) { this.textKey = textKey; }

    public boolean isOnceOnly() { return onceOnly; }
    public void setOnceOnly(boolean onceOnly) { this.onceOnly = onceOnly; }

    public List<DialogueCondition> getConditions() { return conditions; }
    public void setConditions(List<DialogueCondition> conditions) { this.conditions = conditions; }

    public List<DialogueAction> getActions() { return actions; }
    public void setActions(List<DialogueAction> actions) { this.actions = actions; }

    public DialogueCheck getCheck() { return check; }
    public void setCheck(DialogueCheck check) { this.check = check; }

    /** Every line that can follow this answer: the usual one, and the one after a failed skill check. */
    public List<String> nextLines() {
        return Stream.of(targetNodeId, check == null ? null : check.getFailNodeId())
                .filter(id -> id != null && !id.isBlank()).distinct().toList();
    }
}
