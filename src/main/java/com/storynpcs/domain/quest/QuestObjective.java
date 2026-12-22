package com.storynpcs.domain.quest;

import com.fasterxml.jackson.annotation.JsonProperty;

public class QuestObjective {
    public enum Type {
        KILL_ENTITY,
        COLLECT_ITEM,
        VISIT_LOCATION,
        TALK_TO_NPC,
        CUSTOM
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
     * Namespaced handler id for {@link Type#CUSTOM} objectives — the typed
     * extension contract for manual/custom progress sources. Required and
     * ignored otherwise.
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

    public QuestObjective() {}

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

    public String getCustomType() { return customType; }
    public void setCustomType(String customType) { this.customType = customType == null ? "" : customType; }
}
