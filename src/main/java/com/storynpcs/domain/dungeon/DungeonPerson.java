package com.storynpcs.domain.dungeon;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.worldevent.Checks;

/** An NPC that stands in every copy of a dungeon from the beginning. Saving the building writes them here. */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class DungeonPerson {

    /** Whether it has to be beaten in a room whose goal is that. */
    public enum Counts {
        /** When it attacks players by itself, or is a boss. */
        IF_HOSTILE,
        YES,
        NO
    }

    @JsonProperty(required = true)
    private NamespacedId npc;

    @JsonProperty(required = true)
    private DungeonSpot at;

    @JsonProperty
    private Counts counts = Counts.IF_HOSTILE;

    /** Only from this difficulty on, counted from 1. */
    @JsonProperty
    private int fromDifficulty = 1;

    public DungeonPerson() {}

    public DungeonPerson(NamespacedId npc, DungeonSpot at) {
        this.npc = npc;
        this.at = at;
    }

    /** The same settings at another place. */
    public DungeonPerson movedTo(DungeonSpot place) {
        DungeonPerson moved = new DungeonPerson(npc, place);
        moved.counts = counts;
        moved.fromDifficulty = fromDifficulty;
        return moved;
    }

    public NamespacedId getNpc() { return npc; }
    public void setNpc(NamespacedId npc) { this.npc = npc; }

    public DungeonSpot getAt() { return at; }
    public void setAt(DungeonSpot at) { this.at = at; }

    public Counts getCounts() { return counts; }
    public void setCounts(Counts counts) { this.counts = counts == null ? Counts.IF_HOSTILE : counts; }

    public int getFromDifficulty() { return fromDifficulty; }
    public void setFromDifficulty(int number) {
        this.fromDifficulty = Checks.number(number, 1, Dungeon.MAX_DIFFICULTIES, "fromDifficulty");
    }
}
