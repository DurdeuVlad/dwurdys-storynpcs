package com.storynpcs.domain.dialogue;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

public class DialogueAction {
    public enum Type {
        START_QUEST,
        ADVANCE_QUEST,
        COMPLETE_QUEST,
        ADJUST_FACTION,
        GIVE_ITEM,
        EXECUTE_COMMAND,
        /** The NPC plays the animation named by target; it goes on until the next one when the animation repeats. */
        PLAY_ANIMATION,
        /** Opens the NPC's service screen; target names it (trader, banker, ...), blank picks the first. */
        OPEN_ROLE,
        /** Goes on with another conversation of the same NPC; the answer is hidden while that one is unavailable. */
        OPEN_DIALOGUE,
        CLOSE_DIALOGUE,
        /** Gives what another mod can give: customType names it, target which one, value how much. */
        CUSTOM,
        /** The player earns the title named by target. */
        GIVE_TITLE,
        /** Opens the quest board named by target instead of going on with the conversation. */
        OPEN_BOARD,
        /** Opens the window of the dungeon named by target, or of a random one for {@code random}. */
        OPEN_DUNGEON,
        /** The player sees the site named by target in the look named by value from now on; {@code auto} takes that back. */
        SHOW_LOOK;

        /** Whether a line can do this by itself: it must not lead away from the line that is being said. */
        public boolean worksOnLine() {
            return this != OPEN_ROLE && this != OPEN_BOARD && this != OPEN_DUNGEON && this != OPEN_DIALOGUE && this != CLOSE_DIALOGUE;
        }
    }

    @JsonProperty(required = true)
    private Type type;

    @JsonProperty
    private String target = "";

    @JsonProperty
    private String value = "";

    /** CUSTOM only: what is meant, such as {@code lifepath:skill_xp}; see {@link com.storynpcs.integration.OutsideKind}. */
    @JsonProperty
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private String customType = "";

    public DialogueAction() {}

    public DialogueAction(Type type, String target, String value) {
        this.type = type;
        this.target = target;
        this.value = value;
    }

    public DialogueAction copy() {
        DialogueAction copy = new DialogueAction(type, target, value);
        copy.customType = customType;
        return copy;
    }

    public Type getType() { return type; }
    public void setType(Type type) { this.type = type; }

    public String getTarget() { return target; }
    public void setTarget(String target) { this.target = target; }

    public String getValue() { return value; }
    public void setValue(String value) { this.value = value; }

    public String getCustomType() { return customType; }
    public void setCustomType(String customType) { this.customType = customType == null ? "" : customType.trim(); }
}
