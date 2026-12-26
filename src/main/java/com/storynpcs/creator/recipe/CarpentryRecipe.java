package com.storynpcs.creator.recipe;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;

import java.util.List;

/**
 * A carpentry-bench recipe (P8-4): shaped grid of 3x3 or 4x4 namespaced item ids
 * plus an output stack. Validation diagnostics point to the offending slot.
 */
public class CarpentryRecipe {

    public static final int GRID = 9; // 3x3
    public static final int LARGE_GRID = 16; // 4x4
    public static final int SCHEMA_VERSION = 1;

    @JsonProperty
    private int schemaVersion = SCHEMA_VERSION;

    @JsonProperty(required = true)
    private NamespacedId id;

    @JsonProperty(required = true)
    private NamespacedId groupId;

    /** What players see instead of the id of the output; blank for the item's own name. */
    @JsonProperty
    private String name = "";

    /** 9 or 16 entries, row by row; null/empty = empty slot. */
    @JsonProperty
    private List<String> grid = new java.util.ArrayList<>(java.util.Collections.nCopies(GRID, ""));

    /**
     * Name, enchantments and so on that the items of the grid must have, at the same
     * places, written as for NPC equipment; blank for any item of that kind.
     */
    @JsonProperty
    private List<String> gridItemData = new java.util.ArrayList<>();

    @JsonProperty(required = true)
    private String outputItemId;

    @JsonProperty
    private int outputCount = 1;

    /** Name, enchantments and so on of the output, written as for NPC equipment. */
    @JsonProperty
    private String outputItemData = "";

    /** Whether it also works on a normal crafting table; only for 3x3. */
    @JsonProperty
    private boolean craftingTable = false;

    /** Whether the recipe ignores grid position (shapeless). */
    @JsonProperty
    private boolean shapeless = false;

    public CarpentryRecipe() {}

    public int getSchemaVersion() { return schemaVersion; }
    public void setSchemaVersion(int schemaVersion) { this.schemaVersion = schemaVersion; }

    public NamespacedId getId() { return id; }
    public void setId(NamespacedId id) { this.id = id; }

    public NamespacedId getGroupId() { return groupId; }
    public void setGroupId(NamespacedId groupId) { this.groupId = groupId; }

    public List<String> getGrid() { return List.copyOf(grid); }
    public void setGrid(List<String> grid) {
        if (grid != null && grid.size() != GRID && grid.size() != LARGE_GRID) {
            throw new IllegalArgumentException("grid must have " + GRID + " or " + LARGE_GRID + " slots");
        }
        this.grid = grid == null ? new java.util.ArrayList<>(java.util.Collections.nCopies(GRID, ""))
                : new java.util.ArrayList<>(grid);
    }

    public String getName() { return name; }
    public void setName(String name) { this.name = name == null ? "" : name; }

    public List<String> getGridItemData() { return java.util.Collections.unmodifiableList(gridItemData); }
    public void setGridItemData(List<String> gridItemData) {
        this.gridItemData = new java.util.ArrayList<>();
        if (gridItemData != null) gridItemData.forEach(data -> this.gridItemData.add(data == null ? "" : data));
    }

    /** What the item in this place of the grid must have; blank when anything goes. */
    public String itemDataAt(int slot) { return slot < gridItemData.size() ? gridItemData.get(slot) : ""; }

    /** 3 or 4. */
    public int width() { return grid.size() == LARGE_GRID ? 4 : 3; }

    public String getOutputItemData() { return outputItemData; }
    public void setOutputItemData(String outputItemData) {
        this.outputItemData = outputItemData == null ? "" : outputItemData;
    }

    public boolean isCraftingTable() { return craftingTable; }
    public void setCraftingTable(boolean craftingTable) { this.craftingTable = craftingTable; }

    public String getOutputItemId() { return outputItemId; }
    public void setOutputItemId(String outputItemId) { this.outputItemId = outputItemId; }

    public int getOutputCount() { return outputCount; }
    public void setOutputCount(int outputCount) {
        if (outputCount < 1 || outputCount > 64) {
            throw new IllegalArgumentException("outputCount must be in [1,64]");
        }
        this.outputCount = outputCount;
    }

    public boolean isShapeless() { return shapeless; }
    public void setShapeless(boolean shapeless) { this.shapeless = shapeless; }

    /** Load-time diagnostics — slot-accurate. */
    public com.storynpcs.domain.common.ValidationResult validate() {
        var result = new com.storynpcs.domain.common.ValidationResult();
        if (grid.size() != GRID && grid.size() != LARGE_GRID) {
            result.addError("RECIPE_GRID_SIZE", "grid must have " + GRID + " or " + LARGE_GRID
                    + " slots, has " + grid.size());
        }
        if (gridItemData.size() > grid.size()) {
            result.addError("RECIPE_ITEM_DATA_SIZE", "gridItemData has more entries than the grid");
        }
        if (craftingTable && grid.size() != GRID) {
            result.addError("RECIPE_TOO_LARGE", "a crafting table has only " + GRID + " slots: "
                    + "leave craftingTable out, or use a grid of " + GRID);
        }
        for (int i = 0; i < grid.size(); i++) {
            String slot = grid.get(i);
            if (slot != null && !slot.isBlank() && !slot.contains(":")) {
                result.addError("RECIPE_BAD_SLOT", "slot " + i + " is not a namespaced item id: '" + slot + "'");
            }
        }
        if (outputItemId == null || outputItemId.isBlank() || !outputItemId.contains(":")) {
            result.addError("RECIPE_BAD_OUTPUT", "output must be a namespaced item id");
        }
        if (grid.stream().allMatch(s -> s == null || s.isBlank())) {
            result.addError("RECIPE_EMPTY", "recipe has no inputs");
        }
        return result;
    }
}
