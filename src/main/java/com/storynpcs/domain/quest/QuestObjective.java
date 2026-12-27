package com.storynpcs.domain.quest;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

public class QuestObjective {
    public enum Type {
        KILL_ENTITY,
        COLLECT_ITEM,
        VISIT_LOCATION,
        TALK_TO_NPC,
        CUSTOM,
        /** Make an item, by crafting, smelting or any other work of the game. */
        CRAFT_ITEM,
        /** Fish an item out of the water; {@code *} is any catch. */
        FISH_ITEM,
        /** Use a block, or the block at a place. The same block counts once each time the quest runs. */
        USE_BLOCK;

        /** Whether a step can be limited to a region, see {@link QuestObjective#getRegion}. */
        public boolean canBeInRegion() {
            return this == KILL_ENTITY || this == CRAFT_ITEM || this == FISH_ITEM || this == USE_BLOCK;
        }
    }

    @JsonProperty(required = true)
    private String id;

    @JsonProperty(required = true)
    private Type type;

    @JsonProperty(required = true)
    private String target;

    @JsonProperty
    private int requiredCount = 1;

    /**
     * CUSTOM only: what another mod counts, such as {@code lifepath:skill_level}; see
     * {@link com.storynpcs.integration.OutsideKind}. Blank for a step that only conversations,
     * scripts and commands move on.
     */
    @JsonProperty
    private String customType = "";

    /** Optional wording shown to players instead of the generated one. */
    @JsonProperty
    private String description = "";

    /**
     * COLLECT_ITEM only: hand the items over instead of just holding them.
     * They are taken when a TALK_TO_NPC objective listed later is reached, or
     * as soon as the player carries enough when there is none.
     */
    @JsonProperty
    private boolean consume = false;

    /**
     * COLLECT_ITEM only: the name, enchantments and other data an item must have to count, as in
     * {@link com.storynpcs.domain.npc.NpcItemStack}; blank accepts any.
     */
    @JsonProperty
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private String itemData = "";

    /**
     * Where the arrow of the quest tracker leads, a transport location id,
     * {@code x,y,z}, {@code place:<name>} or {@code npc:<id>}. Blank finds it out from the target;
     * {@code none} shows no arrow.
     */
    @JsonProperty
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private String guide = "";

    /** Only what happens in this region counts; blank is anywhere. See {@link Type#canBeInRegion}. */
    @JsonProperty
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private String region = "";

    public QuestObjective() {}

    /** The same step, to change without touching this one. */
    public QuestObjective copy() {
        QuestObjective copy = new QuestObjective(id, type, target, requiredCount);
        copy.customType = customType;
        copy.description = description;
        copy.consume = consume;
        copy.itemData = itemData;
        copy.guide = guide;
        copy.region = region;
        return copy;
    }

    public QuestObjective(String id, Type type, String target, int requiredCount) {
        this.id = id;
        this.type = type;
        this.target = target;
        this.requiredCount = requiredCount;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public Type getType() { return type; }
    public void setType(Type type) { this.type = type; }

    public String getTarget() { return target; }
    public void setTarget(String target) { this.target = target; }

    public int getRequiredCount() { return requiredCount; }
    public void setRequiredCount(int requiredCount) { this.requiredCount = requiredCount; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description == null ? "" : description; }

    public boolean isConsume() { return consume; }
    public void setConsume(boolean consume) { this.consume = consume; }

    public String getItemData() { return itemData; }
    public void setItemData(String itemData) { this.itemData = itemData == null ? "" : itemData; }

    public String getGuide() { return guide; }
    public void setGuide(String guide) { this.guide = guide == null ? "" : guide.trim(); }

    public String getRegion() { return region; }
    public void setRegion(String region) { this.region = region == null ? "" : region.trim(); }

    public String getCustomType() { return customType; }
    public void setCustomType(String customType) { this.customType = customType == null ? "" : customType.trim(); }
}
