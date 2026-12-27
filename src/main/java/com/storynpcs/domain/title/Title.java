package com.storynpcs.domain.title;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dialogue.DialogueGraphValidator;

import java.util.ArrayList;
import java.util.List;

/**
 * Something that a player is called, such as "Goblinbane". Players earn titles and wear one at a
 * time, in a line above their name. Their name itself never changes.
 */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class Title {

    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_NAME = 48;
    public static final int MAX_ABOUT = 256;
    public static final int MAX_CONDITIONS = 16;
    public static final int DEFAULT_COLOR = 0xFFD37F;

    @JsonProperty(required = true)
    private NamespacedId id;

    @JsonProperty
    @JsonInclude(JsonInclude.Include.ALWAYS)
    private int schemaVersion = SCHEMA_VERSION;

    @JsonProperty(required = true)
    private String name = "";

    @JsonProperty
    private int color = DEFAULT_COLOR;

    /** What players read about it in their journal, such as how to earn it. */
    @JsonProperty
    private String about = "";

    /** Whoever meets all of them earns the title at once; without any it is only given. */
    @JsonProperty
    private List<DialogueCondition> conditions = new ArrayList<>();

    /** Whether it stays when the conditions no longer hold. */
    @JsonProperty
    private boolean keep = true;

    /** Whether the journal is silent about it until it is earned. */
    @JsonProperty
    private boolean hidden;

    @JsonProperty
    private boolean enabled = true;

    public Title() {}

    public Title(NamespacedId id, String name) {
        this.id = id;
        setName(name);
    }

    public Title copy() {
        Title copy = new Title(id, name);
        copy.schemaVersion = schemaVersion;
        copy.color = color;
        copy.about = about;
        copy.conditions = new ArrayList<>(conditions.stream().map(DialogueCondition::copy).toList());
        copy.keep = keep;
        copy.hidden = hidden;
        copy.enabled = enabled;
        return copy;
    }

    public ValidationResult validate() {
        ValidationResult result = new ValidationResult();
        if (name.isBlank()) result.addError("TITLE_NAME_MISSING", "Title '" + id + "' has no name");
        for (int i = 0; i < conditions.size(); i++) {
            DialogueGraphValidator.checkCondition(result, "Title '" + id + "' condition " + (i + 1),
                    conditions.get(i), "TITLE_BAD_CONDITION");
        }
        if (!keep && conditions.isEmpty()) {
            result.addWarning("TITLE_KEEP_UNUSED",
                    "Title '" + id + "' has no conditions, so 'keep: false' does nothing");
        }
        return result;
    }

    public NamespacedId getId() { return id; }
    public void setId(NamespacedId id) { this.id = id; }

    public int getSchemaVersion() { return schemaVersion; }
    public void setSchemaVersion(int schemaVersion) { this.schemaVersion = schemaVersion; }

    public String getName() { return name; }
    public void setName(String name) { this.name = text(name, MAX_NAME, "name"); }

    public int getColor() { return color; }
    public void setColor(int color) { this.color = color & 0xFFFFFF; }

    public String getAbout() { return about; }
    public void setAbout(String about) { this.about = text(about, MAX_ABOUT, "about"); }

    public List<DialogueCondition> getConditions() { return conditions; }
    public void setConditions(List<DialogueCondition> conditions) {
        if (conditions != null && conditions.size() > MAX_CONDITIONS) {
            throw new IllegalArgumentException("a title has at most " + MAX_CONDITIONS + " conditions");
        }
        this.conditions = conditions == null ? new ArrayList<>() : new ArrayList<>(conditions);
    }

    public boolean isKeep() { return keep; }
    public void setKeep(boolean keep) { this.keep = keep; }

    public boolean isHidden() { return hidden; }
    public void setHidden(boolean hidden) { this.hidden = hidden; }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    private static String text(String value, int most, String field) {
        if (value != null && value.length() > most) {
            throw new IllegalArgumentException(field + " has at most " + most + " characters");
        }
        return value == null ? "" : value;
    }
}
