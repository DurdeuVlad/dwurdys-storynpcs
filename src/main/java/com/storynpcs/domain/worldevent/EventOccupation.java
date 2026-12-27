package com.storynpcs.domain.worldevent;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.quest.QuestReward;

import java.util.ArrayList;
import java.util.List;

/** After a lost event the enemies hold the place until players drive them out. */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class EventOccupation {

    /** Who stays there; they grow with the players as in the event itself. */
    @JsonProperty
    private List<EventSquad> enemies = new ArrayList<>();

    /** They leave by themselves after so long; 0 when they never do. */
    @JsonProperty
    private int minutes;

    /** NPCs in the place neither trade nor help while it is occupied. */
    @JsonProperty
    private boolean closesServices = true;

    /** The line on the screen of those who are there. */
    @JsonProperty
    private String text = "";

    /** When the last of them is beaten. */
    @JsonProperty
    private EventMoment freed = new EventMoment();

    /** For everybody who helped to free the place. */
    @JsonProperty
    private List<QuestReward> rewards = new ArrayList<>();

    public List<EventSquad> getEnemies() { return enemies; }
    public void setEnemies(List<EventSquad> enemies) {
        this.enemies = Checks.list(enemies, EventStage.MAX_SQUADS, "enemies");
    }

    public int getMinutes() { return minutes; }
    public void setMinutes(int minutes) { this.minutes = Checks.number(minutes, 0, EventStart.MAX_MINUTES, "minutes"); }

    public boolean isClosesServices() { return closesServices; }
    public void setClosesServices(boolean closes) { this.closesServices = closes; }

    public String getText() { return text; }
    public void setText(String text) { this.text = Checks.text(text, WorldEvent.MAX_TEXT, "text"); }

    public EventMoment getFreed() { return freed; }
    public void setFreed(EventMoment freed) { this.freed = freed == null ? new EventMoment() : freed; }

    public List<QuestReward> getRewards() { return rewards; }
    public void setRewards(List<QuestReward> rewards) {
        this.rewards = Checks.list(rewards, WorldEvent.MAX_REWARDS, "rewards");
    }
}
