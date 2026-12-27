package com.storynpcs.domain.check;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;

/**
 * The skill check of an answer in a conversation. Who succeeds goes on as the answer says; who fails hears
 * another line and none of the actions of the answer happen.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class DialogueCheck {

    /** What the answer does once the player has succeeded. */
    public enum AfterPass {
        /** It works without another roll. */
        KEEP,
        /** It is rolled again each time. */
        ROLL,
        /** The answer is gone. */
        HIDE
    }

    /** When a player who failed may try again. */
    public enum AfterFail {
        /** After some time. */
        WAIT,
        /** Once their bonus is higher than it was. */
        BETTER,
        /** Never. */
        NEVER,
        /** At once. */
        ROLL
    }

    public static final int DEFAULT_DIFFICULTY = 12;
    public static final int MAX_DIFFICULTY = 100_000;
    public static final int MAX_WAIT_MINUTES = 525_600; // a year

    @JsonProperty(required = true)
    private NamespacedId id;

    @JsonProperty
    private int difficulty = DEFAULT_DIFFICULTY;

    /** The line that follows when the player fails. */
    @JsonProperty(required = true)
    private String failNodeId;

    @JsonProperty
    private AfterPass afterPass = AfterPass.KEEP;

    @JsonProperty
    private AfterFail afterFail = AfterFail.WAIT;

    /** For {@link AfterFail#WAIT}: how many minutes of real time; null for what the server says. */
    @JsonProperty
    private Integer waitMinutes;

    public DialogueCheck() {}

    public DialogueCheck(NamespacedId id, int difficulty, String failNodeId) {
        this.id = id;
        setDifficulty(difficulty);
        this.failNodeId = failNodeId;
    }

    public DialogueCheck copy() {
        DialogueCheck copy = new DialogueCheck(id, difficulty, failNodeId);
        copy.afterPass = afterPass;
        copy.afterFail = afterFail;
        copy.waitMinutes = waitMinutes;
        return copy;
    }

    public NamespacedId getId() { return id; }
    public void setId(NamespacedId id) { this.id = id; }

    public int getDifficulty() { return difficulty; }
    public void setDifficulty(int difficulty) {
        this.difficulty = SkillCheck.whole(difficulty, 1, MAX_DIFFICULTY, "difficulty");
    }

    public String getFailNodeId() { return failNodeId; }
    public void setFailNodeId(String failNodeId) { this.failNodeId = failNodeId; }

    public AfterPass getAfterPass() { return afterPass; }
    public void setAfterPass(AfterPass afterPass) { this.afterPass = afterPass == null ? AfterPass.KEEP : afterPass; }

    public AfterFail getAfterFail() { return afterFail; }
    public void setAfterFail(AfterFail afterFail) { this.afterFail = afterFail == null ? AfterFail.WAIT : afterFail; }

    public Integer getWaitMinutes() { return waitMinutes; }
    public void setWaitMinutes(Integer waitMinutes) {
        this.waitMinutes = waitMinutes == null ? null
                : SkillCheck.whole(waitMinutes, 0, MAX_WAIT_MINUTES, "waitMinutes");
    }
}
