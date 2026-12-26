package com.storynpcs.domain.block;

import com.fasterxml.jackson.annotation.JsonProperty;

/** A place that a quest can send players to by its name. */
public class LocationSettings extends BlockSettings {

    public static final int MAX_RANGE = 64;

    @JsonProperty
    private String name = "";
    /** Blocks around the block that count as being there. */
    @JsonProperty
    private int range = 4;

    public String getName() { return name; }
    public void setName(String name) { this.name = text("the name", name, MAX_NAME); }

    public int getRange() { return range; }
    public void setRange(int range) { this.range = within("the range", range, 1, MAX_RANGE); }

    /** Capital letters and spaces at the ends make no difference. */
    public boolean isCalled(String other) {
        return !name.isEmpty() && other != null && name.equalsIgnoreCase(other.trim());
    }
}
