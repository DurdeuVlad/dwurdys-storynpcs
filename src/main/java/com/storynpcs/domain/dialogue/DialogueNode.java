package com.storynpcs.domain.dialogue;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.ArrayList;
import java.util.List;

/**
 * A node in the directed dialogue graph.
 */
public class DialogueNode {
    @JsonProperty(required = true)
    private String id;

    @JsonProperty(required = true)
    private String text;

    @JsonProperty
    private String sound = "";

    /** Optional per-node speaker override — blank means the runtime falls back to the NPC name / dialogue title. */
    @JsonProperty
    private String speaker = "";

    /** Optional localization key for the line — blank means the literal {@link #text} is authoritative. */
    @JsonProperty
    private String textKey = "";

    /** What happens every time this line is said; only types with {@link DialogueAction.Type#worksOnLine()}. */
    @JsonProperty
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private List<DialogueAction> actions = new ArrayList<>();

    @JsonProperty
    private List<DialogueEdge> options = new ArrayList<>();

    public DialogueNode() {}

    public DialogueNode(String id, String text) {
        this.id = id;
        this.text = text;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getText() { return text; }
    public void setText(String text) { this.text = text; }

    public String getSound() { return sound; }
    public void setSound(String sound) { this.sound = sound; }

    public String getSpeaker() { return speaker; }
    public void setSpeaker(String speaker) { this.speaker = speaker; }

    public String getTextKey() { return textKey; }
    public void setTextKey(String textKey) { this.textKey = textKey; }

    public List<DialogueAction> getActions() { return actions; }
    public void setActions(List<DialogueAction> actions) {
        this.actions = actions == null ? new ArrayList<>() : actions;
    }

    public List<DialogueEdge> getOptions() { return options; }
    public void setOptions(List<DialogueEdge> options) { this.options = options; }

    public void addOption(DialogueEdge option) {
        this.options.add(option);
    }

    @JsonIgnore
    public boolean isTerminal() {
        return options == null || options.isEmpty();
    }
}
