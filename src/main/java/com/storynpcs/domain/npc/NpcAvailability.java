package com.storynpcs.domain.npc;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.dialogue.DialogueCondition;

import java.util.ArrayList;
import java.util.List;

/**
 * Which players an NPC is there for. Every condition must hold for a player;
 * otherwise the NPC is hidden from that player or turns them away. The
 * conditions are the ones dialogue options use, so authors learn one list.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public class NpcAvailability {

    public static final int MAX_CONDITIONS = 8;

    /** What a player who does not meet the conditions gets. */
    public enum Otherwise {
        /** The player neither sees nor meets the NPC. */
        HIDE,
        /** The player sees the NPC, but it does not talk or offer services. */
        REFUSE
    }

    @JsonProperty
    private Otherwise otherwise = Otherwise.HIDE;

    /** Said to a player who is refused; blank uses a neutral message. */
    @JsonProperty
    private String refusal = "";

    @JsonProperty
    private List<DialogueCondition> conditions = new ArrayList<>();

    public Otherwise getOtherwise() { return otherwise; }
    public void setOtherwise(Otherwise otherwise) {
        this.otherwise = otherwise == null ? Otherwise.HIDE : otherwise;
    }

    public String getRefusal() { return refusal; }
    public void setRefusal(String refusal) {
        String text = refusal == null ? "" : refusal.trim();
        if (text.length() > NpcVoice.MAX_LINE_LENGTH) {
            throw new IllegalArgumentException("refusal is longer than " + NpcVoice.MAX_LINE_LENGTH + " characters");
        }
        this.refusal = text;
    }

    public List<DialogueCondition> getConditions() { return conditions; }
    public void setConditions(List<DialogueCondition> conditions) {
        List<DialogueCondition> checked = new ArrayList<>();
        if (conditions != null) {
            for (DialogueCondition condition : conditions) {
                if (condition == null) throw new IllegalArgumentException("conditions cannot contain null");
                checked.add(condition);
            }
        }
        if (checked.size() > MAX_CONDITIONS) {
            throw new IllegalArgumentException("availability cannot have more than " + MAX_CONDITIONS + " conditions");
        }
        this.conditions = checked;
    }
}
