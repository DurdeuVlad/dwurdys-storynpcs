package com.storynpcs.domain.dialogue;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

public class DialogueCondition {
    public enum Type {
        QUEST_STATUS,     // target: questId, operator: == or !=, value: NOT_STARTED, IN_PROGRESS, COMPLETED
        FACTION_STANDING, // target: factionId, value: HOSTILE, NEUTRAL, FRIENDLY
        FACTION_POINTS,   // target: factionId, operator: >=, <=, ==, value: points
        HAS_ITEM,         // target: itemId, value: count
        HAS_PERMISSION,   // target: permission node
        DIALOGUE_SEEN,    // target: dialogueId, value: true (default) or false
        TIME_OF_DAY,      // target: DAY, NIGHT or a span such as 18:00..22:00
        PLAYER_LEVEL,     // target: LEVEL, operator: >=, <=, >, <, ==, value: experience level
        LEVEL,            // operator: >=, <=, >, <, ==, value: the level that NPCs are compared with, see levels.playerLevelFrom
        REGION,           // target: region id, operator: == (the player is there) or !=
        REGION_FOUND,     // target: region id, operator: == or !=
        WORLD_EVENT,      // target: event id, operator: == or !=, value: RUNNING, OCCUPIED, or WON or LOST for the last time
        DATE,             // target: days of the year such as 12-24 or 12-20..01-06, operator: == or !=
        SCOREBOARD,       // target: objective name, operator: >=, <=, >, <, ==, value: score
        CUSTOM,           // customType: what another mod knows, the rest depends on it
        TITLE,            // target: title id, operator: == (the player has earned it) or !=
        NPC_DEFEATS,      // target: NPC id, operator: >=, <=, >, <, ==, value: how often the player beat it
        GEAR_LEVEL,       // target: item id, #tag or *, operator: >=, <=, >, <, ==, value: the highest level among what the player carries and wears
        DUNGEON,          // target: dungeon id, or with #difficulty for that one or harder, or *; operator, value: how often finished
        BOSS_DROPS,       // target: NPC id, operator: >=, <=, >, <, ==, value: how many different items of its log the player has
        SITE_LOOK,        // target: site id, operator: == or !=, value: the look that the player sees there, or world
        CHECK             // target: skill check id, operator: >=, <=, >, <, ==, value: the bonus of the player
    }

    @JsonProperty(required = true)
    private Type type;

    @JsonProperty(required = true)
    private String target;

    @JsonProperty
    private String operator = "==";

    @JsonProperty
    private String value = "";

    /** CUSTOM only: what is meant, such as {@code lifepath:skill_level}; see {@link com.storynpcs.integration.OutsideKind}. */
    @JsonProperty
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private String customType = "";

    public DialogueCondition() {}

    public DialogueCondition(Type type, String target, String operator, String value) {
        this.type = type;
        this.target = target;
        this.operator = operator;
        this.value = value;
    }

    /** A condition that another mod answers. */
    public static DialogueCondition outside(String customType, String target, String operator, String value) {
        DialogueCondition condition = new DialogueCondition(Type.CUSTOM, target, operator, value);
        condition.setCustomType(customType);
        return condition;
    }

    public DialogueCondition copy() {
        DialogueCondition copy = new DialogueCondition(type, target, operator, value);
        copy.customType = customType;
        return copy;
    }

    public static boolean compare(int actual, String operator, int wanted) {
        return switch (operator == null ? "==" : operator.trim()) {
            case ">=" -> actual >= wanted;
            case "<=" -> actual <= wanted;
            case ">" -> actual > wanted;
            case "<" -> actual < wanted;
            case "!=" -> actual != wanted;
            default -> actual == wanted;
        };
    }

    public Type getType() { return type; }
    public void setType(Type type) { this.type = type; }

    public String getTarget() { return target; }
    public void setTarget(String target) { this.target = target; }

    public String getOperator() { return operator; }
    public void setOperator(String operator) { this.operator = operator; }

    public String getValue() { return value; }
    public void setValue(String value) { this.value = value; }

    public String getCustomType() { return customType; }
    public void setCustomType(String customType) { this.customType = customType == null ? "" : customType.trim(); }
}
