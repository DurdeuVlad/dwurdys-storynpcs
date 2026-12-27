package com.storynpcs.domain.check;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Something players can be good at, such as "Persuasion", and what makes them good at it. Answers in
 * conversations name it in their {@link DialogueCheck} together with how hard they are.
 */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class SkillCheck {

    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_NAME = 32;
    public static final int MAX_ABOUT = 256;
    public static final int MAX_BONUSES = 32;
    public static final int DEFAULT_COLOR = 0x8FD3FF;

    @JsonProperty(required = true)
    private NamespacedId id;

    @JsonProperty
    @JsonInclude(JsonInclude.Include.ALWAYS)
    private int schemaVersion = SCHEMA_VERSION;

    @JsonProperty(required = true)
    private String name = "";

    @JsonProperty
    private int color = DEFAULT_COLOR;

    /** What players read about it, such as what makes them better at it. */
    @JsonProperty
    private String about = "";

    /** See {@link Dice}; blank for the dice of the server. */
    @JsonProperty
    private String dice = "";

    @JsonProperty
    private List<CheckBonus> bonuses = new ArrayList<>();

    public SkillCheck() {}

    public SkillCheck(NamespacedId id, String name) {
        this.id = id;
        setName(name);
    }

    public SkillCheck copy() {
        SkillCheck copy = new SkillCheck(id, name);
        copy.schemaVersion = schemaVersion;
        copy.color = color;
        copy.about = about;
        copy.dice = dice;
        copy.bonuses = new ArrayList<>(bonuses.stream().map(CheckBonus::copy).toList());
        return copy;
    }

    public ValidationResult validate() {
        ValidationResult result = new ValidationResult();
        String who = "Skill check '" + id + "'";
        if (name.isBlank()) result.addError("CHECK_NAME_MISSING", who + " has no name");
        for (int i = 0; i < bonuses.size(); i++) {
            if (bonuses.get(i) == null) result.addError("CHECK_BAD_BONUS", who + " bonus " + (i + 1) + " is empty");
            else bonuses.get(i).check(result, who + " bonus " + (i + 1));
        }
        return result;
    }

    /** The dice of this check, or those of the server. */
    public Dice diceOr(Dice normally) { return dice.isEmpty() ? normally : Dice.parse(dice).orElse(normally); }

    /** For lists in the editor. Dice of its own stand behind the name, such as "Persuasion (3d6)". */
    public String label() { return dice.isEmpty() ? name : name + " (" + dice + ")"; }

    /** The dice in a {@link #label()}. */
    public static Optional<Dice> diceIn(String label) {
        int from = label.lastIndexOf('(');
        return from < 0 || !label.endsWith(")") ? Optional.empty() : Dice.parse(label.substring(from + 1, label.length() - 1));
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

    public String getDice() { return dice; }
    public void setDice(String dice) {
        this.dice = dice == null || dice.isBlank() ? "" : Dice.parse(dice)
                .orElseThrow(() -> new IllegalArgumentException("dice are " + Dice.ALLOWED)).toString();
    }

    public List<CheckBonus> getBonuses() { return bonuses; }
    public void setBonuses(List<CheckBonus> bonuses) {
        if (bonuses != null && bonuses.size() > MAX_BONUSES) {
            throw new IllegalArgumentException("a skill check has at most " + MAX_BONUSES + " bonuses");
        }
        this.bonuses = bonuses == null ? new ArrayList<>() : new ArrayList<>(bonuses);
    }

    static String text(String value, int most, String field) {
        if (value != null && value.length() > most) {
            throw new IllegalArgumentException(field + " has at most " + most + " characters");
        }
        return value == null ? "" : value;
    }

    static int whole(int value, int least, int most, String field) {
        if (value < least || value > most) {
            throw new IllegalArgumentException(field + " goes from " + least + " to " + most);
        }
        return value;
    }
}
