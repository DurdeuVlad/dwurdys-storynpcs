package com.storynpcs.domain.board;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;

/**
 * What a board makes tasks from: either one step with some of its targets and amounts left to
 * chance, such as "defeat 5 to 10 bandits or wolves", or a quest that somebody wrote.
 */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class BoardTask {

    private static final Pattern KEY = Pattern.compile("[a-z0-9_-]{1,32}");
    public static final int MAX_TARGETS = 32;
    public static final int MAX_CONDITIONS = 16;
    public static final int MAX_REWARDS = 32;
    public static final int MAX_WEIGHT = 1000;
    public static final int USUAL_WEIGHT = 10;

    /** Tells the tasks of a board apart. A player keeps a running task as long as its key is there. */
    @JsonProperty(required = true)
    private String key = "";

    /** This quest, just as it is written; then nothing below counts but the weight and the conditions. */
    @JsonProperty
    private NamespacedId quest;

    /** {@code @target} and {@code @count} in it are filled in; blank is the name of the target. */
    @JsonProperty
    private String title = "";

    @JsonProperty
    private String description = "";

    /** What there is to do. Its target is one of those that can come. */
    @JsonProperty
    private QuestObjective step;

    /** What else can come instead of the target of the step. */
    @JsonProperty
    private List<String> otherTargets = new ArrayList<>();

    /** The amount is anything from that of the step up to this; 0 is always that of the step. */
    @JsonProperty
    private int mostCount;

    /** As in a quest: how long there is to finish it, 0 for as long as they like. */
    @JsonProperty
    private int timeLimitSeconds;

    @JsonProperty
    private List<QuestReward> rewards = new ArrayList<>();

    /** Whether the rewards are for the smallest amount and grow with it. */
    @JsonProperty
    private boolean rewardsGrow;

    /** How often it comes, compared with the other tasks. */
    @JsonProperty
    private int weight = USUAL_WEIGHT;

    /** Who gets it. */
    @JsonProperty
    private List<DialogueCondition> conditions = new ArrayList<>();

    public BoardTask() {}

    public BoardTask(String key, QuestObjective step) {
        setKey(key);
        this.step = step;
    }

    /** Whether there is something to do at all. */
    @JsonIgnore
    public boolean isUsable() {
        return quest != null || step != null && step.getType() != null && !targets().isEmpty();
    }

    /** Everything that can come, each once. */
    public List<String> targets() {
        var all = new LinkedHashSet<String>();
        if (step != null && step.getTarget() != null) all.add(step.getTarget().trim());
        otherTargets.forEach(target -> all.add(target.trim()));
        all.remove("");
        return List.copyOf(all);
    }

    public int leastCount() { return step == null ? 1 : Math.max(1, step.getRequiredCount()); }

    public int highestCount() { return Math.max(leastCount(), mostCount); }

    public String getKey() { return key; }
    public void setKey(String key) {
        if (key == null || !KEY.matcher(key).matches()) {
            throw new IllegalArgumentException("a task key has 1 to 32 characters of a-z, 0-9, _ and -, not '" + key + "'");
        }
        this.key = key;
    }

    public NamespacedId getQuest() { return quest; }
    public void setQuest(NamespacedId quest) { this.quest = quest; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title == null ? "" : title; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description == null ? "" : description; }

    public QuestObjective getStep() { return step; }
    public void setStep(QuestObjective step) { this.step = step; }

    public List<String> getOtherTargets() { return otherTargets; }
    public void setOtherTargets(List<String> targets) {
        this.otherTargets = listOf(targets, MAX_TARGETS, "other targets");
    }

    public int getMostCount() { return mostCount; }
    public void setMostCount(int mostCount) { this.mostCount = Math.max(0, mostCount); }

    public int getTimeLimitSeconds() { return timeLimitSeconds; }
    public void setTimeLimitSeconds(int seconds) { this.timeLimitSeconds = seconds; }

    public List<QuestReward> getRewards() { return rewards; }
    public void setRewards(List<QuestReward> rewards) { this.rewards = listOf(rewards, MAX_REWARDS, "rewards"); }

    public boolean isRewardsGrow() { return rewardsGrow; }
    public void setRewardsGrow(boolean rewardsGrow) { this.rewardsGrow = rewardsGrow; }

    public int getWeight() { return weight; }
    public void setWeight(int weight) { this.weight = Math.max(1, Math.min(MAX_WEIGHT, weight)); }

    public List<DialogueCondition> getConditions() { return conditions; }
    public void setConditions(List<DialogueCondition> conditions) {
        this.conditions = listOf(conditions, MAX_CONDITIONS, "conditions");
    }

    static <T> List<T> listOf(List<T> values, int most, String what) {
        if (values == null) return new ArrayList<>();
        if (values.size() > most) throw new IllegalArgumentException("at most " + most + " " + what);
        if (values.stream().anyMatch(java.util.Objects::isNull)) throw new IllegalArgumentException("empty entries in the " + what);
        return new ArrayList<>(values);
    }
}
