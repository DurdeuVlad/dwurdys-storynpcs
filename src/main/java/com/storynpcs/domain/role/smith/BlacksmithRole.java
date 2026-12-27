package com.storynpcs.domain.role.smith;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.ItemKind;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Optional;

/** An NPC that makes weapons, tools and armor better, level by level, for a price and materials. */
public class BlacksmithRole {

    public static final int MAX_LEVEL = 99;
    public static final int MAX_STEPS = 20;
    public static final int MAX_ITEMS = 32;

    /** Which gear this smith works on. */
    public enum Takes { EVERYTHING, WEAPONS, ARMOR, CHOSEN }

    /** The highest level that this smith can make. */
    @JsonProperty
    private int maxLevel = 9;

    @JsonProperty
    private Takes takes = Takes.EVERYTHING;

    /** CHOSEN only: item ids, or tags such as {@code #minecraft:swords}. */
    @JsonProperty
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private List<String> items = new ArrayList<>();

    /** Percent by which the next try gets likelier after each one that did not work, until one does. */
    @JsonProperty
    private int failBonus = 10;

    /** An item that players can add, so that nothing happens to their gear when the try does not work; null for none. */
    @JsonProperty
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private UpgradeCost protection;

    @JsonProperty
    @JsonInclude(JsonInclude.Include.ALWAYS)
    private List<UpgradeStep> steps = usualSteps();

    /** Nobody loses anything but the price. */
    public static List<UpgradeStep> usualSteps() {
        return new ArrayList<>(List.of(
                new UpgradeStep(1, 100, 2, UpgradeCost.of("minecraft:iron_ingot", 2)),
                new UpgradeStep(4, 70, 4, UpgradeCost.of("minecraft:gold_ingot", 2)),
                new UpgradeStep(7, 40, 8, UpgradeCost.of("minecraft:diamond", 1))));
    }

    public BlacksmithRole() {}

    public int getMaxLevel() { return maxLevel; }
    public void setMaxLevel(int maxLevel) { this.maxLevel = UpgradeStep.between(1, maxLevel, MAX_LEVEL, "maxLevel"); }

    public Takes getTakes() { return takes; }
    public void setTakes(Takes takes) { this.takes = takes == null ? Takes.EVERYTHING : takes; }

    public List<String> getItems() { return items; }
    public void setItems(List<String> items) {
        if (items != null && items.size() > MAX_ITEMS) {
            throw new IllegalArgumentException("a blacksmith has at most " + MAX_ITEMS + " items");
        }
        this.items = items == null ? new ArrayList<>() : new ArrayList<>(items);
    }

    public int getFailBonus() { return failBonus; }
    public void setFailBonus(int failBonus) { this.failBonus = UpgradeStep.between(0, failBonus, 100, "failBonus"); }

    public UpgradeCost getProtection() { return protection; }
    public void setProtection(UpgradeCost protection) { this.protection = protection; }

    public List<UpgradeStep> getSteps() { return steps; }
    public void setSteps(List<UpgradeStep> steps) {
        if (steps != null && steps.size() > MAX_STEPS) {
            throw new IllegalArgumentException("a blacksmith has at most " + MAX_STEPS + " steps");
        }
        this.steps = steps == null ? usualSteps() : new ArrayList<>(steps);
    }

    /** What it takes to get an item to {@code level}; empty when this smith can't. */
    public Optional<UpgradeStep> stepTo(int level) {
        if (level > maxLevel) return Optional.empty();
        UpgradeStep best = null;
        for (UpgradeStep step : steps) {
            if (step.getFrom() <= level && (best == null || step.getFrom() > best.getFrom())) best = step;
        }
        return Optional.ofNullable(best);
    }

    /** Percent; {@code failures} is how often the item failed in a row. */
    public int chance(UpgradeStep step, int failures) {
        return (int) Math.min(100, step.getChance() + (long) failBonus * Math.max(0, failures));
    }

    /** The whole price of a try, each item once. */
    public List<UpgradeCost> costs(UpgradeStep step, boolean isProtected) {
        Map<ItemKind, Integer> sum = new LinkedHashMap<>();
        if (step.getPrice() > 0) sum.merge(step.getPriceItem(), step.getPrice(), Integer::sum);
        for (UpgradeCost material : step.getMaterials()) sum.merge(material.item(), material.count(), Integer::sum);
        if (isProtected && protection != null) sum.merge(protection.item(), protection.count(), Integer::sum);
        // Four materials, a price and a protection of 100,000 each fit into an int, but not into a cost.
        return sum.entrySet().stream()
                .map(cost -> new UpgradeCost(cost.getKey(), Math.min(cost.getValue(), UpgradeCost.MAX_COUNT))).toList();
    }

    /** Whether a try at this step can harm the item, which is all that a protection prevents. */
    public static boolean isRisky(UpgradeStep step) {
        return step.getOnFail() != UpgradeStep.OnFail.NOTHING && step.getChance() < 100;
    }
}
