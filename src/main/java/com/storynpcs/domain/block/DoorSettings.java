package com.storynpcs.domain.block;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;

import java.util.ArrayList;
import java.util.List;

/** A door that only some players can open. */
public class DoorSettings extends BlockSettings {

    /** The door it looks like. */
    @JsonProperty
    private NamespacedId look = NamespacedId.of("minecraft:oak_door");
    /** Told to a player who cannot open it; blank for the usual text. */
    @JsonProperty
    private String message = "";
    /** Whether a redstone signal opens it. */
    @JsonProperty
    private boolean redstone = false;
    /** Seconds until it closes by itself; 0 for never. */
    @JsonProperty
    private int closeAfter = 0;
    @JsonProperty
    private List<NamespacedId> scripts = new ArrayList<>();
    /** Who can open it: players who meet all of these. Without any, everybody. */
    @JsonProperty
    private List<DialogueCondition> conditions = new ArrayList<>();

    public NamespacedId getLook() { return look; }
    public void setLook(NamespacedId look) { this.look = look == null ? NamespacedId.of("minecraft:oak_door") : look; }

    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = text("the message", message, MAX_MESSAGE); }

    public boolean isRedstone() { return redstone; }
    public void setRedstone(boolean redstone) { this.redstone = redstone; }

    public int getCloseAfter() { return closeAfter; }
    public void setCloseAfter(int closeAfter) { this.closeAfter = within("the time", closeAfter, 0, 600); }

    public List<NamespacedId> getScripts() { return scripts; }
    public void setScripts(List<NamespacedId> scripts) { this.scripts = scripts(scripts); }

    public List<DialogueCondition> getConditions() { return conditions; }
    public void setConditions(List<DialogueCondition> conditions) { this.conditions = conditions(conditions); }
}
