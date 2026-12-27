package com.storynpcs.domain.check;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dialogue.DialogueGraphValidator;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Something that helps or hinders a player in a skill check. It is {@code amount}, or {@code amount} for every
 * {@code per} of a number that the server knows about the player, such as their Scholarship skill in Lifepath.
 */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class CheckBonus {

    public static final int MAX_NAME = 32;
    public static final int MAX_AMOUNT = 1000;
    public static final int MAX_PER = 1_000_000;
    public static final int MAX_CONDITIONS = 8;

    /** The conditions that ask for a number, so a bonus can grow with it. */
    public static final Set<DialogueCondition.Type> NUMBERS = java.util.Collections.unmodifiableSet(java.util.EnumSet.of(
            DialogueCondition.Type.LEVEL, DialogueCondition.Type.PLAYER_LEVEL, DialogueCondition.Type.CUSTOM,
            DialogueCondition.Type.FACTION_POINTS, DialogueCondition.Type.NPC_DEFEATS, DialogueCondition.Type.GEAR_LEVEL,
            DialogueCondition.Type.DUNGEON, DialogueCondition.Type.BOSS_DROPS, DialogueCondition.Type.SCOREBOARD));

    /** What players read beside the number; blank for a name that fits what it comes from. */
    @JsonProperty
    private String name = "";

    @JsonProperty
    private int amount = 1;

    /** Null when the amount does not grow with anything. */
    @JsonProperty
    private DialogueCondition.Type from;

    @JsonProperty
    private String target = "";

    /** {@code from: CUSTOM} only, such as {@code lifepath:skill_level}. */
    @JsonProperty
    private String customType = "";

    @JsonProperty
    private int per = 1;

    /** The most that it can add, or take away when the amount is negative; 0 for no limit. */
    @JsonProperty
    private int most;

    /** All of them have to hold, or the bonus does not count. */
    @JsonProperty
    private List<DialogueCondition> conditions = new ArrayList<>();

    public CheckBonus() {}

    public CheckBonus(String name, int amount) {
        setName(name);
        setAmount(amount);
    }

    public CheckBonus copy() {
        CheckBonus copy = new CheckBonus(name, amount);
        copy.from = from;
        copy.target = target;
        copy.customType = customType;
        copy.per = per;
        copy.most = most;
        copy.conditions = new ArrayList<>(conditions.stream().map(DialogueCondition::copy).toList());
        return copy;
    }

    /** What it is worth when the player has {@code number} of what it grows with. */
    public int worth(int number) {
        long worth = from == null ? amount : (long) Math.floorDiv(number, per) * amount;
        long limit = most == 0 ? Integer.MAX_VALUE / 64 : most;
        return (int) Math.clamp(worth, -limit, limit);
    }

    void check(ValidationResult result, String where) {
        if (from != null) {
            if (!NUMBERS.contains(from)) {
                result.addError("CHECK_BAD_BONUS", where + " can't grow with " + from + ", use one of " + NUMBERS);
            } else {
                // Asks for the same as a condition about that number, so the same rules hold for its target.
                DialogueCondition question = new DialogueCondition(from, from == DialogueCondition.Type.LEVEL
                        || from == DialogueCondition.Type.PLAYER_LEVEL ? "LEVEL" : target, ">=", "1");
                question.setCustomType(customType);
                DialogueGraphValidator.checkCondition(result, where, question, "CHECK_BAD_BONUS");
                if (from == DialogueCondition.Type.CUSTOM && com.storynpcs.integration.OutsideMod
                        .kind(customType, com.storynpcs.integration.OutsideKind.Use.CONDITION)
                        .filter(kind -> kind.measure() != com.storynpcs.integration.OutsideKind.Measure.NUMBER).isPresent()) {
                    result.addError("CHECK_BAD_BONUS", where + " can't grow with '" + customType
                            + "', which is no number; make it a condition of the bonus");
                }
            }
        }
        if (amount == 0) result.addWarning("CHECK_IDLE_BONUS", where + " has the amount 0, so it does nothing");
        for (DialogueCondition condition : conditions) {
            DialogueGraphValidator.checkCondition(result, where + " condition", condition, "CHECK_BAD_BONUS");
            if (condition != null && condition.getType() == DialogueCondition.Type.CHECK) {
                result.addError("CHECK_BAD_BONUS", where + " can't depend on a skill check");
            }
        }
    }

    public String getName() { return name; }
    public void setName(String name) { this.name = SkillCheck.text(name, MAX_NAME, "name"); }

    public int getAmount() { return amount; }
    public void setAmount(int amount) { this.amount = SkillCheck.whole(amount, -MAX_AMOUNT, MAX_AMOUNT, "amount"); }

    public DialogueCondition.Type getFrom() { return from; }
    public void setFrom(DialogueCondition.Type from) { this.from = from; }

    public String getTarget() { return target; }
    public void setTarget(String target) { this.target = target == null ? "" : target.trim(); }

    public String getCustomType() { return customType; }
    public void setCustomType(String customType) { this.customType = customType == null ? "" : customType.trim(); }

    public int getPer() { return per; }
    public void setPer(int per) { this.per = SkillCheck.whole(per, 1, MAX_PER, "per"); }

    public int getMost() { return most; }
    public void setMost(int most) { this.most = SkillCheck.whole(most, 0, MAX_AMOUNT, "most"); }

    public List<DialogueCondition> getConditions() { return conditions; }
    public void setConditions(List<DialogueCondition> conditions) {
        if (conditions != null && conditions.size() > MAX_CONDITIONS) {
            throw new IllegalArgumentException("a bonus has at most " + MAX_CONDITIONS + " conditions");
        }
        this.conditions = conditions == null ? new ArrayList<>() : new ArrayList<>(conditions);
    }
}
