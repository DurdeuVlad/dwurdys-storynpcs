package com.storynpcs.domain.block;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.dialogue.DialogueCondition;

import java.util.ArrayList;
import java.util.List;

/** An invisible wall that only lets some players through. */
public class BorderSettings extends BlockSettings {

    public static final int MAX_WIDTH = 64;
    public static final int MAX_HEIGHT = 256;

    /** Blocks from one end to the other, with the block in the middle. */
    @JsonProperty
    private int width = 1;
    @JsonProperty
    private int height = 10;
    /** Told to a player who is held back; blank for the usual text. */
    @JsonProperty
    private String message = "";
    /** Who may pass: players who meet all of these. Without any, nobody may. */
    @JsonProperty
    private List<DialogueCondition> conditions = new ArrayList<>();

    public int getWidth() { return width; }
    public void setWidth(int width) { this.width = within("the width", width, 1, MAX_WIDTH); }

    public int getHeight() { return height; }
    public void setHeight(int height) { this.height = within("the height", height, 1, MAX_HEIGHT); }

    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = text("the message", message, MAX_MESSAGE); }

    public List<DialogueCondition> getConditions() { return conditions; }
    public void setConditions(List<DialogueCondition> conditions) { this.conditions = conditions(conditions); }
}
