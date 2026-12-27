package com.storynpcs.domain.worldevent;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;

import java.util.ArrayList;
import java.util.List;

/** One part of an event, such as a wave. The next one begins when its goal is reached. */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class EventStage {

    public enum Goal {
        /** Beat every enemy of the stage. */
        DEFEAT,
        /** Hold out until the time of the stage is over. */
        SURVIVE,
        /** Stand at the place, with no enemy on it, for {@link #getAmount} seconds. */
        HOLD,
        /** Throw {@link #getAmount} of an item on the ground at the place. */
        GATHER,
        /** Bring a caravan to the end of its way. */
        ESCORT
    }

    public static final int MAX_SECONDS = 3600;
    public static final int MAX_SQUADS = 16;
    public static final int MAX_ROUTE = 64;
    public static final int MAX_CARAVAN = 12;
    public static final int MAX_AMOUNT = 100_000;

    @JsonProperty
    private String name = "";

    /** What to do, in the words of the author; without it a sentence that fits the goal. */
    @JsonProperty
    private String text = "";

    @JsonProperty
    @JsonInclude(JsonInclude.Include.ALWAYS)
    private Goal goal = Goal.DEFEAT;

    /** HOLD: seconds, GATHER: items. */
    @JsonProperty
    private int amount = 30;

    /** GATHER: what to bring. */
    @JsonProperty
    private ItemKind item;

    /** SURVIVE: how long. Otherwise the event is lost when the goal is not reached in time; 0 for no limit. */
    @JsonProperty
    private int seconds;

    /** Time to breathe before the stage begins. */
    @JsonProperty
    private int pauseSeconds = 5;

    @JsonProperty
    private List<EventSquad> enemies = new ArrayList<>();

    /** HOLD and GATHER: where; without it the middle of the event. */
    @JsonProperty
    private EventPoint at;

    /** HOLD and GATHER: how near to it counts. */
    @JsonProperty
    private int radius = 6;

    /** ESCORT: the NPCs that walk, the leader first. The event is lost when the leader is beaten. */
    @JsonProperty
    private List<NamespacedId> caravan = new ArrayList<>();

    /** ESCORT: their way. They come at its first point. */
    @JsonProperty
    private List<EventPoint> route = new ArrayList<>();

    /** ESCORT: how fast they walk, 100 for the usual pace. */
    @JsonProperty
    private int speedPercent = 80;

    /** ESCORT: they only go on while a player is within so many blocks; 0 when they do not mind. */
    @JsonProperty
    private int waitBlocks = 24;

    /** Plays when the stage begins. */
    @JsonProperty
    private NamespacedId scene;

    public String getName() { return name; }
    public void setName(String name) { this.name = Checks.text(name, WorldEvent.MAX_NAME, "name"); }

    public String getText() { return text; }
    public void setText(String text) { this.text = Checks.text(text, WorldEvent.MAX_TEXT, "text"); }

    public Goal getGoal() { return goal; }
    public void setGoal(Goal goal) { this.goal = goal == null ? Goal.DEFEAT : goal; }

    public int getAmount() { return amount; }
    public void setAmount(int amount) { this.amount = Checks.number(amount, 1, MAX_AMOUNT, "amount"); }

    public ItemKind getItem() { return item; }
    public void setItem(ItemKind item) { this.item = item; }

    public int getSeconds() { return seconds; }
    public void setSeconds(int seconds) { this.seconds = Checks.number(seconds, 0, MAX_SECONDS, "seconds"); }

    public int getPauseSeconds() { return pauseSeconds; }
    public void setPauseSeconds(int seconds) { this.pauseSeconds = Checks.number(seconds, 0, MAX_SECONDS, "pauseSeconds"); }

    public List<EventSquad> getEnemies() { return enemies; }
    public void setEnemies(List<EventSquad> enemies) { this.enemies = Checks.list(enemies, MAX_SQUADS, "enemies"); }

    public EventPoint getAt() { return at; }
    public void setAt(EventPoint at) { this.at = at; }

    public int getRadius() { return radius; }
    public void setRadius(int radius) { this.radius = Checks.number(radius, 1, 64, "radius"); }

    public List<NamespacedId> getCaravan() { return caravan; }
    public void setCaravan(List<NamespacedId> caravan) { this.caravan = Checks.list(caravan, MAX_CARAVAN, "caravan"); }

    public List<EventPoint> getRoute() { return route; }
    public void setRoute(List<EventPoint> route) { this.route = Checks.list(route, MAX_ROUTE, "route"); }

    public int getSpeedPercent() { return speedPercent; }
    public void setSpeedPercent(int percent) { this.speedPercent = Checks.number(percent, 10, 300, "speedPercent"); }

    public int getWaitBlocks() { return waitBlocks; }
    public void setWaitBlocks(int blocks) { this.waitBlocks = Checks.number(blocks, 0, 128, "waitBlocks"); }

    public NamespacedId getScene() { return scene; }
    public void setScene(NamespacedId scene) { this.scene = scene; }

    /** Whether there is a way to reach its goal. */
    public boolean hasGoal() { return missingForGoal() == null; }

    private String missingForGoal() {
        return switch (goal) {
            case DEFEAT -> enemies.isEmpty() ? "has nobody to defeat: 'enemies' is empty" : null;
            case SURVIVE -> seconds == 0 ? "needs 'seconds', the time to hold out" : null;
            case HOLD -> null;
            case GATHER -> item == null ? "needs an 'item' to gather" : null;
            case ESCORT -> caravan.isEmpty() ? "needs NPCs in 'caravan'"
                    : route.size() < 2 ? "needs a 'route' of at least two points" : null;
        };
    }

    /** What is wrong with it, or null. */
    public String problem() {
        if (!hasGoal()) return missingForGoal();
        for (int i = 0; i < enemies.size(); i++) {
            EventSquad squad = enemies.get(i);
            if (squad.getId() == null) return "has no 'id' for its enemies number " + (i + 1);
            if (goal == Goal.ESCORT && squad.getAtPoint() > route.size()) {
                return "lets its enemies number " + (i + 1) + " wait for point " + squad.getAtPoint()
                        + ", and its route has " + route.size();
            }
        }
        return null;
    }
}
