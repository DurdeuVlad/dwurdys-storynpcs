package com.storynpcs.domain.site;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.dialogue.DialogueCondition;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** One way in which a {@link Site} can look, such as "ruins". Its blocks are in a file of their own. */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class Look {

    /** What the world itself looks like, where no look is seen. */
    public static final String WORLD = "world";
    /** Lets the conditions decide again, after a look was given to a player. */
    public static final String AUTO = "auto";

    public static final int MAX_NAME = 48;
    public static final int MAX_MESSAGE = 256;
    public static final int MAX_CONDITIONS = 16;
    private static final Pattern KEY = Pattern.compile("[a-z0-9_-]{1,32}");

    /** The word for it in conditions and commands; also the name of its file. */
    @JsonProperty(required = true)
    private String key = "";

    @JsonProperty
    private String name = "";

    /** Who meets all of them sees this look. Without any, only those see it who are given it. */
    @JsonProperty
    private List<DialogueCondition> conditions = new ArrayList<>();

    /** What a player reads when the place changes to this look while they are there. */
    @JsonProperty
    private String message = "";

    /** What they hear at the same time. */
    @JsonProperty
    private String sound = "";

    public Look() {}

    public Look(String key, String name) {
        this.key = key;
        this.name = name;
    }

    /** Whether something can be the word for a look. */
    public static boolean isKey(String text) {
        return text != null && KEY.matcher(text).matches() && !text.equals(WORLD) && !text.equals(AUTO);
    }

    public String getKey() { return key; }
    public void setKey(String key) { this.key = key == null ? "" : key.trim(); }

    public String getName() { return name; }
    public void setName(String name) { this.name = Site.text(name, MAX_NAME, "the name of a look"); }

    /** What people read: the name, or the word when it has none. */
    @JsonIgnore
    public String getShownName() { return name.isBlank() ? key : name; }

    public List<DialogueCondition> getConditions() { return conditions; }
    public void setConditions(List<DialogueCondition> conditions) {
        if (conditions != null && conditions.size() > MAX_CONDITIONS) {
            throw new IllegalArgumentException("a look has at most " + MAX_CONDITIONS + " conditions");
        }
        this.conditions = conditions == null ? new ArrayList<>() : new ArrayList<>(conditions);
    }

    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = Site.text(message, MAX_MESSAGE, "the message of a look"); }

    public String getSound() { return sound; }
    public void setSound(String sound) { this.sound = sound == null ? "" : sound.trim(); }
}
