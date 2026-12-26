package com.storynpcs.domain.block;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;

import java.util.ArrayList;
import java.util.List;

/** A place where a building goes up. */
public class BuilderSettings extends BlockSettings {

    public static final int MAX_OFFSET = 128;
    public static final int MAX_RANGE = 128;

    /** What sets the building off. */
    public enum Start { BUTTON, PLAYER_NEAR, REDSTONE }

    /** Who puts it up. */
    public enum Builder {
        /** The block itself, within moments. */
        BLOCK,
        /** NPCs with the builder job and no building of their own, by hand. */
        NPCS
    }

    /** The schematic; null for none yet. */
    @JsonProperty
    private NamespacedId building;
    /** Quarter turns clockwise. */
    @JsonProperty
    private int turns = 0;
    /** From the block to the corner with the lowest coordinates. */
    @JsonProperty
    private int offsetX = 1;
    @JsonProperty
    private int offsetY = 0;
    @JsonProperty
    private int offsetZ = 1;
    @JsonProperty
    private Start start = Start.BUTTON;
    /** For {@link Start#PLAYER_NEAR}: how near the player has to be. */
    @JsonProperty
    private int range = 16;
    @JsonProperty
    private Builder builder = Builder.BLOCK;
    /** For {@link Start#PLAYER_NEAR}: what the player has to meet. */
    @JsonProperty
    private List<DialogueCondition> conditions = new ArrayList<>();

    public NamespacedId getBuilding() { return building; }
    public void setBuilding(NamespacedId building) { this.building = building; }

    public int getTurns() { return turns; }
    public void setTurns(int turns) { this.turns = within("the rotation", turns, 0, 3); }

    public int getOffsetX() { return offsetX; }
    public void setOffsetX(int offsetX) { this.offsetX = within("the offset", offsetX, -MAX_OFFSET, MAX_OFFSET); }

    public int getOffsetY() { return offsetY; }
    public void setOffsetY(int offsetY) { this.offsetY = within("the offset", offsetY, -MAX_OFFSET, MAX_OFFSET); }

    public int getOffsetZ() { return offsetZ; }
    public void setOffsetZ(int offsetZ) { this.offsetZ = within("the offset", offsetZ, -MAX_OFFSET, MAX_OFFSET); }

    public Start getStart() { return start; }
    public void setStart(Start start) { this.start = start == null ? Start.BUTTON : start; }

    public int getRange() { return range; }
    public void setRange(int range) { this.range = within("the range", range, 1, MAX_RANGE); }

    public Builder getBuilder() { return builder; }
    public void setBuilder(Builder builder) { this.builder = builder == null ? Builder.BLOCK : builder; }

    public List<DialogueCondition> getConditions() { return conditions; }
    public void setConditions(List<DialogueCondition> conditions) { this.conditions = conditions(conditions); }
}
