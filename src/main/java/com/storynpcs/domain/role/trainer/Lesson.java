package com.storynpcs.domain.role.trainer;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.dialogue.DialogueCondition;

import java.util.ArrayList;
import java.util.List;

/**
 * One thing that a trainer teaches. {@code customType}, {@code target} and {@code amount} say what
 * the player gets, the same way as in a quest reward of the type CUSTOM.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public class Lesson {

    public static final int MAX_TITLE = 64;
    public static final int MAX_LOCKED_TEXT = 128;
    public static final int MAX_CONDITIONS = 8;

    /** Never changes: how often a player had the lesson is remembered under it. */
    @JsonProperty
    private String id = "";

    /** Blank shows what the player gets. */
    @JsonProperty
    private String title = "";

    @JsonProperty
    private String customType = "";

    @JsonProperty
    private String target = "";

    @JsonProperty
    private int amount = 1;

    @JsonProperty
    private ItemKind priceItem = ItemKind.EMERALD;

    /** 0 = free. */
    @JsonProperty
    private int price = 1;

    /** Experience levels of the game that the lesson costs on top. */
    @JsonProperty
    private int priceLevels = 0;

    /** Who gets the lesson; all must hold. */
    @JsonProperty
    private List<DialogueCondition> conditions = new ArrayList<>();

    /** What the player reads while the conditions do not hold; blank lets the mod say it. */
    @JsonProperty
    private String lockedText = "";

    /** Leaves the lesson out of the window while the conditions do not hold. */
    @JsonProperty
    @JsonInclude(JsonInclude.Include.NON_DEFAULT)
    private boolean hideLocked = false;

    /** How often one player can have the lesson; 0 = no limit. */
    @JsonProperty
    private int timesPerPlayer = 0;

    /** Time before the same player can have the lesson again. */
    @JsonProperty
    private int waitTicks = 0;

    public Lesson() {}

    public Lesson(String id, String customType, String target, int amount) {
        setId(id);
        setCustomType(customType);
        setTarget(target);
        setAmount(amount);
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = text(id); }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = text(title); }

    public String getCustomType() { return customType; }
    public void setCustomType(String customType) { this.customType = text(customType); }

    public String getTarget() { return target; }
    public void setTarget(String target) { this.target = text(target); }

    public int getAmount() { return amount; }
    public void setAmount(int amount) { this.amount = atLeast(1, amount, "amount"); }

    public ItemKind getPriceItem() { return priceItem; }
    public void setPriceItem(ItemKind priceItem) { this.priceItem = ItemKind.orEmerald(priceItem); }

    public int getPrice() { return price; }
    public void setPrice(int price) { this.price = atLeast(0, price, "price"); }

    public int getPriceLevels() { return priceLevels; }
    public void setPriceLevels(int priceLevels) { this.priceLevels = atLeast(0, priceLevels, "priceLevels"); }

    public List<DialogueCondition> getConditions() { return conditions; }
    public void setConditions(List<DialogueCondition> conditions) {
        if (conditions != null && conditions.size() > MAX_CONDITIONS) {
            throw new IllegalArgumentException("a lesson has at most " + MAX_CONDITIONS + " conditions");
        }
        this.conditions = conditions == null ? new ArrayList<>() : new ArrayList<>(conditions);
    }

    public String getLockedText() { return lockedText; }
    public void setLockedText(String lockedText) { this.lockedText = text(lockedText); }

    public boolean isHideLocked() { return hideLocked; }
    public void setHideLocked(boolean hideLocked) { this.hideLocked = hideLocked; }

    public int getTimesPerPlayer() { return timesPerPlayer; }
    public void setTimesPerPlayer(int timesPerPlayer) {
        this.timesPerPlayer = atLeast(0, timesPerPlayer, "timesPerPlayer");
    }

    public int getWaitTicks() { return waitTicks; }
    public void setWaitTicks(int waitTicks) { this.waitTicks = atLeast(0, waitTicks, "waitTicks"); }

    private static String text(String text) { return text == null ? "" : text.trim(); }

    private static int atLeast(int least, int value, String name) {
        if (value < least) throw new IllegalArgumentException(name + " must be " + least + " or more");
        return value;
    }
}
