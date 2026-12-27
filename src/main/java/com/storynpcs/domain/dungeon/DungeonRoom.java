package com.storynpcs.domain.dungeon;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.worldevent.Checks;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.worldevent.EventSquad;

import java.util.ArrayList;
import java.util.List;

/**
 * One part of a dungeon, with something to do. The rooms come one after the other; all places count
 * from the corner of the land of a copy, see {@link Dungeon}.
 */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class DungeonRoom {

    public enum Goal {
        /** Beat everybody who comes in this room, and every enemy that stands in its area. */
        DEFEAT,
        /** Get there: one player in the area of the room. */
        REACH,
        /** Use a block, such as a lever, a button or an altar; it can ask for an item, such as a key. */
        USE,
        /** Hold out for {@link #getSeconds} seconds. */
        SURVIVE,
        /** Stand in the area, with no enemy in it, for {@link #getSeconds} seconds. */
        HOLD
    }

    public static final int MAX_SECONDS = 3600;
    public static final int MAX_SQUADS = 16;
    public static final int MAX_OPENS = 16;
    public static final int MAX_COUNT = 1000;

    @JsonProperty
    private String name = "";

    /** What to do, in the words of the author; without it a sentence that fits the goal. */
    @JsonProperty
    private String text = "";

    @JsonProperty
    @JsonInclude(JsonInclude.Include.ALWAYS)
    private Goal goal = Goal.DEFEAT;

    /** Where the room is. It begins when somebody comes in; without an area as soon as the one before is done. */
    @JsonProperty
    private RegionArea area;

    /** SURVIVE and HOLD: how long. */
    @JsonProperty
    private int seconds = 30;

    /** USE: the block. */
    @JsonProperty
    private EventPoint block;

    /** USE: what it takes, or null when a click is enough. */
    @JsonProperty
    private ItemKind item;

    @JsonProperty
    private int itemCount = 1;

    /** They come when the room begins, on top of those who stand here from the beginning. */
    @JsonProperty
    private List<EventSquad> enemies = new ArrayList<>();

    /** The blocks in these boxes disappear when the room is done, such as the bars of a gate. */
    @JsonProperty
    private List<RegionArea> opens = new ArrayList<>();

    /** From the beginning of this room on, players who are beaten come back here. */
    @JsonProperty
    private DungeonSpot checkpoint;

    /** Whether players see where to go, where to stand or what to use. */
    @JsonProperty
    private boolean showPlace = true;

    /** Plays when the room begins. */
    @JsonProperty
    private NamespacedId scene;

    /** What is missing to reach its goal, or null. */
    public String problem() {
        if (area == null && (goal == Goal.REACH || goal == Goal.HOLD)) return "needs an 'area'";
        if (goal == Goal.USE && block == null) return "needs a 'block' to use";
        if (goal == Goal.DEFEAT && area == null && enemies.isEmpty()) {
            return "has nobody to defeat: it needs 'enemies', or an 'area' where enemies stand";
        }
        for (int i = 0; i < enemies.size(); i++) {
            if (enemies.get(i).getId() == null) return "has no 'id' for its enemies number " + (i + 1);
        }
        return null;
    }

    public String getName() { return name; }
    public void setName(String name) { this.name = Checks.text(name, Dungeon.MAX_NAME, "name"); }

    public String getText() { return text; }
    public void setText(String text) { this.text = Checks.text(text, Dungeon.MAX_TEXT, "text"); }

    public Goal getGoal() { return goal; }
    public void setGoal(Goal goal) { this.goal = goal == null ? Goal.DEFEAT : goal; }

    public RegionArea getArea() { return area; }
    public void setArea(RegionArea area) { this.area = area; }

    public int getSeconds() { return seconds; }
    public void setSeconds(int seconds) { this.seconds = Checks.number(seconds, 1, MAX_SECONDS, "seconds"); }

    public EventPoint getBlock() { return block; }
    public void setBlock(EventPoint block) { this.block = block; }

    public ItemKind getItem() { return item; }
    public void setItem(ItemKind item) { this.item = item; }

    public int getItemCount() { return itemCount; }
    public void setItemCount(int count) { this.itemCount = Checks.number(count, 1, MAX_COUNT, "itemCount"); }

    public List<EventSquad> getEnemies() { return enemies; }
    public void setEnemies(List<EventSquad> enemies) { this.enemies = Checks.list(enemies, MAX_SQUADS, "enemies"); }

    public List<RegionArea> getOpens() { return opens; }
    public void setOpens(List<RegionArea> opens) { this.opens = Checks.list(opens, MAX_OPENS, "opens"); }

    public DungeonSpot getCheckpoint() { return checkpoint; }
    public void setCheckpoint(DungeonSpot checkpoint) { this.checkpoint = checkpoint; }

    public boolean isShowPlace() { return showPlace; }
    public void setShowPlace(boolean show) { this.showPlace = show; }

    public NamespacedId getScene() { return scene; }
    public void setScene(NamespacedId scene) { this.scene = scene; }
}
