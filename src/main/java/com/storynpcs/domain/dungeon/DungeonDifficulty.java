package com.storynpcs.domain.dungeon;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.worldevent.Checks;

import java.util.ArrayList;
import java.util.List;

/** How hard a dungeon is. The same building, with stronger enemies, less time or fewer lives, and better rewards. */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class DungeonDifficulty {

    public static final int MAX_PERCENT = 10_000;
    public static final int MAX_LEVEL = 1000;
    public static final String KEY = "[a-z0-9_-]{1,32}";

    /** What the record of a player keeps it by, so do not change it afterwards. */
    @JsonProperty(required = true)
    private String key = "normal";

    @JsonProperty
    private String name = "";

    /** The level of NPCs that take theirs from the region; 0 to leave it as it is. */
    @JsonProperty
    private int level;

    @JsonProperty
    private int healthPercent = 100;

    @JsonProperty
    private int damagePercent = 100;

    /** How many enemies come with the rooms. */
    @JsonProperty
    private int countPercent = 100;

    /** The dungeon is lost when it is not done in time; 0 for no limit. */
    @JsonProperty
    private int minutes;

    /** How often players of the party may be beaten, all together; 0 for no limit. */
    @JsonProperty
    private int lives;

    /** Only for those who have finished the difficulty before this one. */
    @JsonProperty
    private boolean afterPrevious;

    @JsonProperty
    private List<DialogueCondition> conditions = new ArrayList<>();

    /** In the chest, on top of the rewards of the dungeon. */
    @JsonProperty
    private List<QuestReward> rewards = new ArrayList<>();

    public DungeonDifficulty() {}

    public DungeonDifficulty(String key, String name) {
        setKey(key);
        setName(name);
    }

    public String getKey() { return key; }
    public void setKey(String key) {
        if (key == null || !key.matches(KEY)) {
            throw new IllegalArgumentException("the key of a difficulty has 1 to 32 letters a to z, digits, - and _");
        }
        this.key = key;
    }

    public String getName() { return name; }
    public void setName(String name) { this.name = Checks.text(name, Dungeon.MAX_NAME, "name"); }

    /** What players read. */
    public String shownName() { return name.isBlank() ? key : name; }

    public int getLevel() { return level; }
    public void setLevel(int level) { this.level = Checks.number(level, 0, MAX_LEVEL, "level"); }

    public int getHealthPercent() { return healthPercent; }
    public void setHealthPercent(int percent) { this.healthPercent = Checks.number(percent, 1, MAX_PERCENT, "healthPercent"); }

    public int getDamagePercent() { return damagePercent; }
    public void setDamagePercent(int percent) { this.damagePercent = Checks.number(percent, 0, MAX_PERCENT, "damagePercent"); }

    public int getCountPercent() { return countPercent; }
    public void setCountPercent(int percent) { this.countPercent = Checks.number(percent, 1, MAX_PERCENT, "countPercent"); }

    public int getMinutes() { return minutes; }
    public void setMinutes(int minutes) { this.minutes = Checks.number(minutes, 0, 1440, "minutes"); }

    public int getLives() { return lives; }
    public void setLives(int lives) { this.lives = Checks.number(lives, 0, 1000, "lives"); }

    public boolean isAfterPrevious() { return afterPrevious; }
    public void setAfterPrevious(boolean after) { this.afterPrevious = after; }

    public List<DialogueCondition> getConditions() { return conditions; }
    public void setConditions(List<DialogueCondition> conditions) {
        this.conditions = Checks.list(conditions, Dungeon.MAX_CONDITIONS, "conditions");
    }

    public List<QuestReward> getRewards() { return rewards; }
    public void setRewards(List<QuestReward> rewards) { this.rewards = Checks.list(rewards, Dungeon.MAX_REWARDS, "rewards"); }
}
