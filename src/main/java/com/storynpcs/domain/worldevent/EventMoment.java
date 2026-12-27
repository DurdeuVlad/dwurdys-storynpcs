package com.storynpcs.domain.worldevent;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;

import java.util.ArrayList;
import java.util.List;

/** What the world does when an event begins, is won, is lost, or when a place is free again. */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class EventMoment {

    public static final int MAX_COMMANDS = 16;
    public static final int MAX_COMMAND = 1024;

    /** What players read; without it a sentence with the name of the event. */
    @JsonProperty
    private String text = "";

    @JsonProperty
    private String sound = "";

    /** Plays at the middle of the event. */
    @JsonProperty
    private NamespacedId scene;

    /** Run by the server. {@code %x%}, {@code %y%} and {@code %z%} are the middle of the event. */
    @JsonProperty
    private List<String> commands = new ArrayList<>();

    /** Another event that follows. */
    @JsonProperty
    private NamespacedId next;

    public String getText() { return text; }
    public void setText(String text) { this.text = Checks.text(text, WorldEvent.MAX_TEXT, "text"); }

    public String getSound() { return sound; }
    public void setSound(String sound) { this.sound = Checks.text(sound, WorldEvent.MAX_TEXT, "sound"); }

    public NamespacedId getScene() { return scene; }
    public void setScene(NamespacedId scene) { this.scene = scene; }

    public List<String> getCommands() { return commands; }
    public void setCommands(List<String> commands) {
        List<String> checked = Checks.list(commands, MAX_COMMANDS, "commands");
        checked.forEach(command -> Checks.text(command, MAX_COMMAND, "a command"));
        this.commands = checked;
    }

    public NamespacedId getNext() { return next; }
    public void setNext(NamespacedId next) { this.next = next; }
}
