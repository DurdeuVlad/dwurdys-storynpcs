package com.storynpcs.domain.board;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;

import java.util.ArrayList;
import java.util.List;

/** What one player has from one board. Whether a task is begun or done stands with the quests. */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public final class BoardRecord {

    /** Chests that nobody opens do not pile up forever. */
    static final int MAX_CHESTS = 7;

    /** Since when the tasks are there, in seconds since 1970. */
    @JsonProperty
    private long since;

    @JsonProperty
    private List<NamespacedId> tasks = new ArrayList<>();

    @JsonProperty
    private int swaps;

    @JsonProperty
    private boolean chestOpened;

    /** From the times before, earned and not opened. */
    @JsonProperty
    private int oldChests;

    public BoardRecord copy() {
        BoardRecord copy = new BoardRecord();
        copy.since = since;
        copy.tasks = new ArrayList<>(tasks);
        copy.swaps = swaps;
        copy.chestOpened = chestOpened;
        copy.oldChests = oldChests;
        return copy;
    }

    public long getSince() { return since; }
    public void setSince(long since) { this.since = since; }

    public List<NamespacedId> getTasks() { return tasks; }
    public void setTasks(List<NamespacedId> tasks) { this.tasks = tasks == null ? new ArrayList<>() : new ArrayList<>(tasks); }

    public int getSwaps() { return swaps; }
    public void setSwaps(int swaps) { this.swaps = Math.max(0, swaps); }

    public boolean isChestOpened() { return chestOpened; }
    public void setChestOpened(boolean opened) { this.chestOpened = opened; }

    public int getOldChests() { return oldChests; }
    public void setOldChests(int chests) { this.oldChests = Math.max(0, Math.min(MAX_CHESTS, chests)); }
}
