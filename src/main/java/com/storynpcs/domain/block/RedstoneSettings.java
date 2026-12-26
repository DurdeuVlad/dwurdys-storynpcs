package com.storynpcs.domain.block;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.dialogue.DialogueCondition;

import java.util.ArrayList;
import java.util.List;

/** A redstone signal while a player who meets the conditions is near. */
public class RedstoneSettings extends BlockSettings {

    public static final int MAX_DISTANCE = 128;

    /** Blocks to a player at which the signal starts. */
    @JsonProperty
    private int onDistance = 12;
    /** The signal stays until nobody is within this distance, so that it does not flicker. */
    @JsonProperty
    private int offDistance = 20;
    /** Whether each direction has its own distance. */
    @JsonProperty
    private boolean box = false;
    @JsonProperty
    private int onX = 12;
    @JsonProperty
    private int onY = 4;
    @JsonProperty
    private int onZ = 12;
    @JsonProperty
    private int offX = 20;
    @JsonProperty
    private int offY = 8;
    @JsonProperty
    private int offZ = 20;
    @JsonProperty
    private List<DialogueCondition> conditions = new ArrayList<>();

    public int getOnDistance() { return onDistance; }
    public void setOnDistance(int onDistance) {
        this.onDistance = within("the distance", onDistance, 1, MAX_DISTANCE);
    }

    public int getOffDistance() { return offDistance; }
    public void setOffDistance(int offDistance) {
        this.offDistance = within("the distance", offDistance, 1, MAX_DISTANCE);
    }

    public boolean isBox() { return box; }
    public void setBox(boolean box) { this.box = box; }

    public int getOnX() { return onX; }
    public void setOnX(int onX) { this.onX = within("the distance", onX, 0, MAX_DISTANCE); }

    public int getOnY() { return onY; }
    public void setOnY(int onY) { this.onY = within("the distance", onY, 0, MAX_DISTANCE); }

    public int getOnZ() { return onZ; }
    public void setOnZ(int onZ) { this.onZ = within("the distance", onZ, 0, MAX_DISTANCE); }

    public int getOffX() { return offX; }
    public void setOffX(int offX) { this.offX = within("the distance", offX, 0, MAX_DISTANCE); }

    public int getOffY() { return offY; }
    public void setOffY(int offY) { this.offY = within("the distance", offY, 0, MAX_DISTANCE); }

    public int getOffZ() { return offZ; }
    public void setOffZ(int offZ) { this.offZ = within("the distance", offZ, 0, MAX_DISTANCE); }

    public List<DialogueCondition> getConditions() { return conditions; }
    public void setConditions(List<DialogueCondition> conditions) { this.conditions = conditions(conditions); }

    /** Whether a player this far away starts the signal, or keeps it on when it is. */
    public boolean reaches(double dx, double dy, double dz, boolean on) {
        if (box) {
            return Math.abs(dx) <= (on ? Math.max(onX, offX) : onX) + 0.5
                    && Math.abs(dy) <= (on ? Math.max(onY, offY) : onY) + 0.5
                    && Math.abs(dz) <= (on ? Math.max(onZ, offZ) : onZ) + 0.5;
        }
        double distance = on ? Math.max(onDistance, offDistance) : onDistance;
        return dx * dx + dy * dy + dz * dz <= distance * distance;
    }
}
