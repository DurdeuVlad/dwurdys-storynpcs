package com.storynpcs.domain.role.smith;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.dialogue.DialogueCondition;

import java.util.ArrayList;
import java.util.List;

/** What an upgrade costs and how it can end, for one level and those after it, until the next step begins. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public class UpgradeStep {

    public static final int MAX_MATERIALS = 4;
    public static final int MAX_CONDITIONS = 8;

    /** What a try that does not work does to the item. */
    public enum OnFail { NOTHING, LEVEL_LOST, BREAKS }

    /** The first level that an item gets with this step: 1 makes a plain sword a sword +1. */
    @JsonProperty
    private int from = 1;

    /** Percent. */
    @JsonProperty
    private int chance = 100;

    @JsonProperty
    private OnFail onFail = OnFail.NOTHING;

    @JsonProperty
    private ItemKind priceItem = ItemKind.EMERALD;

    /** 0 = only materials. */
    @JsonProperty
    private int price = 1;

    @JsonProperty
    private List<UpgradeCost> materials = new ArrayList<>();

    /** Who can have it; all must hold. */
    @JsonProperty
    private List<DialogueCondition> conditions = new ArrayList<>();

    public UpgradeStep() {}

    public UpgradeStep(int from, int chance, int price, UpgradeCost... materials) {
        setFrom(from);
        setChance(chance);
        setPrice(price);
        setMaterials(List.of(materials));
    }

    public int getFrom() { return from; }
    public void setFrom(int from) { this.from = between(1, from, BlacksmithRole.MAX_LEVEL, "from"); }

    public int getChance() { return chance; }
    public void setChance(int chance) { this.chance = between(1, chance, 100, "chance"); }

    public OnFail getOnFail() { return onFail; }
    public void setOnFail(OnFail onFail) { this.onFail = onFail == null ? OnFail.NOTHING : onFail; }

    public ItemKind getPriceItem() { return priceItem; }
    public void setPriceItem(ItemKind priceItem) { this.priceItem = ItemKind.orEmerald(priceItem); }

    public int getPrice() { return price; }
    public void setPrice(int price) { this.price = between(0, price, UpgradeCost.MAX_COUNT, "price"); }

    public List<UpgradeCost> getMaterials() { return materials; }
    public void setMaterials(List<UpgradeCost> materials) {
        if (materials != null && materials.size() > MAX_MATERIALS) {
            throw new IllegalArgumentException("an upgrade takes at most " + MAX_MATERIALS + " materials");
        }
        this.materials = materials == null ? new ArrayList<>() : new ArrayList<>(materials);
    }

    public List<DialogueCondition> getConditions() { return conditions; }
    public void setConditions(List<DialogueCondition> conditions) {
        if (conditions != null && conditions.size() > MAX_CONDITIONS) {
            throw new IllegalArgumentException("an upgrade has at most " + MAX_CONDITIONS + " conditions");
        }
        this.conditions = conditions == null ? new ArrayList<>() : new ArrayList<>(conditions);
    }

    static int between(int least, int value, int most, String name) {
        if (value < least || value > most) {
            throw new IllegalArgumentException(name + " must be " + least + " to " + most + " (was " + value + ")");
        }
        return value;
    }
}
