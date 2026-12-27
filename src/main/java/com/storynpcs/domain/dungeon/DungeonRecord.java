package com.storynpcs.domain.dungeon;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.HashMap;
import java.util.Map;

/** What one player has done in one dungeon. The rules are in {@link DungeonBook}. */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public final class DungeonRecord {

    /** The day or week that {@link #chests} are counted in, in seconds since 1970. */
    @JsonProperty
    private long since;

    /** Chests opened in that time. */
    @JsonProperty
    private int chests;

    /** How often it was finished, by the key of the difficulty. */
    @JsonProperty
    private Map<String, Integer> finished = new HashMap<>();

    /** The shortest time in seconds, by the key of the difficulty. */
    @JsonProperty
    private Map<String, Integer> best = new HashMap<>();

    public DungeonRecord copy() {
        DungeonRecord copy = new DungeonRecord();
        copy.since = since;
        copy.chests = chests;
        copy.finished = new HashMap<>(finished);
        copy.best = new HashMap<>(best);
        return copy;
    }

    /** At any difficulty. */
    public int times() { return finished.values().stream().mapToInt(Integer::intValue).sum(); }

    public long getSince() { return since; }
    public void setSince(long since) { this.since = since; }

    public int getChests() { return chests; }
    public void setChests(int chests) { this.chests = Math.max(0, chests); }

    public Map<String, Integer> getFinished() { return finished; }
    public void setFinished(Map<String, Integer> finished) {
        this.finished = finished == null ? new HashMap<>() : new HashMap<>(finished);
    }

    public Map<String, Integer> getBest() { return best; }
    public void setBest(Map<String, Integer> best) { this.best = best == null ? new HashMap<>() : new HashMap<>(best); }
}
