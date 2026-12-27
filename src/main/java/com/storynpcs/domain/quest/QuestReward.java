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

    public QuestReward() {}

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

    public int getAmount() { return amount; }
    public void setAmount(int amount) { this.amount = amount; }
}
