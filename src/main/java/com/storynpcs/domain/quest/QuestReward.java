package com.storynpcs.domain.quest;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

public class QuestReward {
    public enum Type {
        EXPERIENCE,
        ITEM,
        FACTION_POINTS,
        COMMAND,
        /** What another mod gives, see {@link QuestReward#getCustomType}. */
        CUSTOM,
        /** The title named by target; its amount does not matter. */
        TITLE
    }

    @JsonProperty(required = true)
    private Type type;

    @JsonProperty(required = true)
    private String target;

    @JsonProperty
    private int amount = 1;

    /** ITEM only: name, enchantments and other data of the item, as in {@link com.storynpcs.domain.npc.NpcItemStack}. */
    @JsonProperty
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private String itemData = "";

    /** CUSTOM only: what is meant, such as {@code lifepath:skill_xp}; see {@link com.storynpcs.integration.OutsideKind}. */
    @JsonProperty
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private String customType = "";

    /** What players read instead of the usual text; without it nobody is told about a COMMAND. */
    @JsonProperty
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private String description = "";

    /** How often the player gets it, in percent. */
    @JsonProperty
    @JsonInclude(value = JsonInclude.Include.CUSTOM, valueFilter = Always.class)
    private int chance = ALWAYS;

    /** The player gets one of all rewards of this kind, the one they pick. */
    @JsonProperty
    @JsonInclude(JsonInclude.Include.NON_DEFAULT)
    private boolean pick;

    public static final int ALWAYS = 100;

    /** Leaves the usual chance out of files. */
    static final class Always {
        @Override public boolean equals(Object other) { return other instanceof Integer chance && chance == ALWAYS; }
        @Override public int hashCode() { return ALWAYS; }
    }

    public QuestReward() {}

    /** The same reward, to change without touching this one. */
    public QuestReward copy() {
        QuestReward copy = new QuestReward(type, target, amount);
        copy.itemData = itemData;
        copy.customType = customType;
        copy.description = description;
        copy.chance = chance;
        copy.pick = pick;
        return copy;
    }

    public QuestReward(Type type, String target, int amount) {
        this.type = type;
        this.target = target;
        this.amount = amount;
    }

    public Type getType() { return type; }
    public void setType(Type type) { this.type = type; }

    public String getTarget() { return target; }
    public void setTarget(String target) { this.target = target; }

    public String getItemData() { return itemData; }
    public void setItemData(String itemData) { this.itemData = itemData == null ? "" : itemData; }

    public String getCustomType() { return customType; }
    public void setCustomType(String customType) { this.customType = customType == null ? "" : customType.trim(); }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description == null ? "" : description.trim(); }

    public int getChance() { return chance; }
    public void setChance(int chance) { this.chance = chance; }

    public boolean isPick() { return pick; }
    public void setPick(boolean pick) { this.pick = pick; }

    public int getAmount() { return amount; }
    public void setAmount(int amount) { this.amount = amount; }
}
