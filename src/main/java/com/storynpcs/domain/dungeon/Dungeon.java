package com.storynpcs.domain.dungeon;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.board.BoardReset;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.region.RegionRule;
import com.storynpcs.domain.worldevent.Checks;
import com.storynpcs.domain.worldevent.EventGrowth;
import com.storynpcs.domain.worldevent.EventMoment;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.worldevent.WorldEvent;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * A dungeon that every party gets its own copy of. Its building is a file of its own; this says what
 * happens in it. All places count from the corner of the land of a copy, where x and z are 0. That corner
 * never moves, however the building grows; {@code /storynpcs dungeon where} says the place of a player.
 */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class Dungeon {

    /** What is above a building without a roof. The time never changes. */
    public enum Sky { NIGHT, DAY }

    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_NAME = 64;
    public static final int MAX_TEXT = 256;
    public static final int MAX_ROOMS = 64;
    public static final int MAX_PEOPLE = 512;
    public static final int MAX_DIFFICULTIES = 16;
    public static final int MAX_CONDITIONS = 16;
    public static final int MAX_REWARDS = 32;
    public static final int MAX_PLAYERS = 100;
    public static final int MAX_CHESTS = 1000;
    public static final int MAX_COPIES = 1000;
    public static final int MAX_PRICE = 100_000;

    @JsonProperty(required = true)
    private NamespacedId id;

    @JsonProperty
    @JsonInclude(JsonInclude.Include.ALWAYS)
    private int schemaVersion = SCHEMA_VERSION;

    @JsonProperty(required = true)
    private String name = "";

    /** What the window and the journal tell about it. */
    @JsonProperty
    private String about = "";

    /** While false nobody can go in. */
    @JsonProperty
    private boolean enabled = true;

    /** Of the bar at the top of the screen. */
    @JsonProperty
    private WorldEvent.Color color = WorldEvent.Color.PURPLE;

    @JsonProperty
    private Sky sky = Sky.NIGHT;

    @JsonProperty
    private String music = "";

    // ---- who may go in ----

    @JsonProperty
    private int minPlayers = 1;

    @JsonProperty
    private int maxPlayers = 5;

    /** Every member of the party has to meet them. */
    @JsonProperty
    private List<DialogueCondition> conditions = new ArrayList<>();

    /** Each player pays so much of {@link #priceItem} at the door; 0 when it is free. */
    @JsonProperty
    private int price;

    @JsonProperty
    private ItemKind priceItem = ItemKind.EMERALD;

    /** So many copies at once; other parties wait in line. 0 for as many as the server allows. */
    @JsonProperty
    private int maxCopies;

    /** Whether a random dungeon can be this one. */
    @JsonProperty
    private boolean inRandom = true;

    // ---- what is in it ----

    /** Where the block of the building with the lowest coordinates belongs. Saving the building sets it. */
    @JsonProperty
    @JsonInclude(JsonInclude.Include.ALWAYS)
    private EventPoint corner = new EventPoint(0, 64, 0);

    /** Where players arrive; null before the building is saved for the first time. */
    @JsonProperty
    private DungeonSpot arrival;

    @JsonProperty
    @JsonInclude(JsonInclude.Include.ALWAYS)
    private List<DungeonRoom> rooms = new ArrayList<>();

    @JsonProperty
    private List<DungeonPerson> people = new ArrayList<>();

    @JsonProperty
    @JsonInclude(JsonInclude.Include.ALWAYS)
    private List<DungeonDifficulty> difficulties = new ArrayList<>();

    @JsonProperty
    private EventGrowth growth = new EventGrowth();

    /** What is allowed inside. Without a word here nobody builds, and nobody hurts other players. */
    @JsonProperty
    private Map<RegionRule, RegionRule.Decision> rules = new EnumMap<>(RegionRule.class);

    // ---- what comes of it ----

    /** Where the chest at the end appears; without it everybody gets the rewards at once. */
    @JsonProperty
    private DungeonSpot chest;

    /** For every player of the party. */
    @JsonProperty
    private List<QuestReward> rewards = new ArrayList<>();

    /** On top, once a day, for whoever let the server choose the dungeon. */
    @JsonProperty
    private List<QuestReward> randomRewards = new ArrayList<>();

    /** So many chests for each player until {@link #reset}; 0 for no limit. */
    @JsonProperty
    private int chests;

    @JsonProperty
    private BoardReset reset = BoardReset.DAILY;

    /** Whether somebody without chests left can still come along, without rewards. */
    @JsonProperty
    private boolean playWithoutChests = true;

    @JsonProperty
    private EventMoment started = new EventMoment();

    @JsonProperty
    private EventMoment won = new EventMoment();

    @JsonProperty
    private EventMoment lost = new EventMoment();

    public Dungeon() {}

    /** A dungeon that works as soon as its building is saved. */
    public Dungeon(NamespacedId id, String name) {
        this.id = id;
        setName(name);
        difficulties.add(new DungeonDifficulty("normal", "Normal"));
    }

    // ---- what it means ----

    public Optional<DungeonDifficulty> difficulty(String key) {
        return difficulties.stream().filter(one -> one.getKey().equals(key)).findFirst();
    }

    /** Counted from 0; -1 when there is no such difficulty. */
    public int numberOf(String key) {
        for (int i = 0; i < difficulties.size(); i++) if (difficulties.get(i).getKey().equals(key)) return i;
        return -1;
    }

    public RegionRule.Decision decision(RegionRule rule) {
        RegionRule.Decision said = rules.get(rule);
        if (said != null) return said;
        return rule == RegionRule.USE || rule == RegionRule.CONTAINERS ? RegionRule.Decision.ALLOW : RegionRule.Decision.DENY;
    }

    /** Everything that the server runs by itself for this dungeon. */
    @JsonIgnore
    public Stream<String> getAllCommands() {
        Stream<QuestReward> given = Stream.concat(Stream.of(rewards, randomRewards),
                difficulties.stream().map(DungeonDifficulty::getRewards)).flatMap(List::stream);
        return Stream.concat(Stream.of(started, won, lost).flatMap(moment -> moment.getCommands().stream()),
                given.filter(reward -> reward.getType() == QuestReward.Type.COMMAND)
                        .map(reward -> String.valueOf(reward.getTarget())));
    }

    public ValidationResult validate() {
        ValidationResult result = ValidationResult.valid();
        String it = "Dungeon '" + id + "' ";
        if (name.isBlank()) result.addError("DUNGEON_WITHOUT_NAME", it + "needs a 'name'");
        if (minPlayers > maxPlayers) {
            result.addError("DUNGEON_PLAYERS_REVERSED", it + "has a 'minPlayers' above its 'maxPlayers'");
        }
        if (reset == BoardReset.HOURS) result.addError("DUNGEON_BAD_RESET", it + "needs DAILY or WEEKLY as its 'reset'");
        for (int i = 0; i < rooms.size(); i++) {
            String problem = rooms.get(i).problem();
            if (problem != null) result.addError("DUNGEON_BAD_ROOM", it + "room " + (i + 1) + " " + problem);
        }
        for (int i = 0; i < people.size(); i++) {
            if (people.get(i).getNpc() == null || people.get(i).getAt() == null) {
                result.addError("DUNGEON_BAD_PERSON", it + "people number " + (i + 1) + " needs an 'npc' and a place in 'at'");
            }
        }
        if (difficulties.isEmpty()) {
            result.addError("DUNGEON_WITHOUT_DIFFICULTY", it + "needs at least one entry in 'difficulties'");
        }
        Set<String> keys = new HashSet<>();
        for (int i = 0; i < difficulties.size(); i++) {
            DungeonDifficulty difficulty = difficulties.get(i);
            if (!keys.add(difficulty.getKey())) {
                result.addError("DUNGEON_SAME_DIFFICULTY", it + "has two difficulties with the key '" + difficulty.getKey() + "'");
            }
            if (i == 0 && difficulty.isAfterPrevious()) {
                result.addError("DUNGEON_NOTHING_BEFORE", it + "has no difficulty before '" + difficulty.getKey()
                        + "', so it cannot be 'afterPrevious'");
            }
            checkRewards(result, it, "difficulties number " + (i + 1) + " rewards", difficulty.getRewards());
        }
        checkRewards(result, it, "rewards", rewards);
        checkRewards(result, it, "randomRewards", randomRewards);
        if (Stream.of(started, won, lost).anyMatch(moment -> moment.getNext() != null)) {
            result.addError("DUNGEON_HAS_NO_NEXT", it + "cannot begin an event with 'next'; use a command for it");
        }
        return result;
    }

    private static void checkRewards(ValidationResult result, String it, String field, List<QuestReward> rewards) {
        for (int i = 0; i < rewards.size(); i++) {
            QuestReward reward = rewards.get(i);
            boolean needsTarget = reward.getType() != QuestReward.Type.EXPERIENCE;
            if (reward.getType() == null || needsTarget && (reward.getTarget() == null || reward.getTarget().isBlank())) {
                result.addError("DUNGEON_BAD_REWARD", it + field + " number " + (i + 1) + " needs a 'type' and a 'target'");
            } else if (reward.getAmount() < 1 && reward.getType() != QuestReward.Type.FACTION_POINTS) {
                result.addError("DUNGEON_BAD_REWARD", it + field + " number " + (i + 1) + " needs an 'amount' of at least 1");
            }
        }
    }

    // ---- fields ----

    public NamespacedId getId() { return id; }
    public void setId(NamespacedId id) { this.id = id; }

    public int getSchemaVersion() { return schemaVersion; }
    public void setSchemaVersion(int schemaVersion) { this.schemaVersion = schemaVersion; }

    public String getName() { return name; }
    public void setName(String name) { this.name = Checks.text(name, MAX_NAME, "name"); }

    public String getAbout() { return about; }
    public void setAbout(String about) { this.about = Checks.text(about, MAX_TEXT, "about"); }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public WorldEvent.Color getColor() { return color; }
    public void setColor(WorldEvent.Color color) { this.color = color == null ? WorldEvent.Color.PURPLE : color; }

    public Sky getSky() { return sky; }
    public void setSky(Sky sky) { this.sky = sky == null ? Sky.NIGHT : sky; }

    public String getMusic() { return music; }
    public void setMusic(String music) { this.music = Checks.text(music, MAX_TEXT, "music"); }

    public int getMinPlayers() { return minPlayers; }
    public void setMinPlayers(int players) { this.minPlayers = Checks.number(players, 1, MAX_PLAYERS, "minPlayers"); }

    public int getMaxPlayers() { return maxPlayers; }
    public void setMaxPlayers(int players) { this.maxPlayers = Checks.number(players, 1, MAX_PLAYERS, "maxPlayers"); }

    public List<DialogueCondition> getConditions() { return conditions; }
    public void setConditions(List<DialogueCondition> conditions) {
        this.conditions = Checks.list(conditions, MAX_CONDITIONS, "conditions");
    }

    public int getPrice() { return price; }
    public void setPrice(int price) { this.price = Checks.number(price, 0, MAX_PRICE, "price"); }

    public ItemKind getPriceItem() { return priceItem; }
    public void setPriceItem(ItemKind item) { this.priceItem = ItemKind.orEmerald(item); }

    public int getMaxCopies() { return maxCopies; }
    public void setMaxCopies(int copies) { this.maxCopies = Checks.number(copies, 0, MAX_COPIES, "maxCopies"); }

    public boolean isInRandom() { return inRandom; }
    public void setInRandom(boolean inRandom) { this.inRandom = inRandom; }

    public EventPoint getCorner() { return corner; }
    public void setCorner(EventPoint corner) { this.corner = corner == null ? new EventPoint(0, 64, 0) : corner; }

    public DungeonSpot getArrival() { return arrival; }
    public void setArrival(DungeonSpot arrival) { this.arrival = arrival; }

    public List<DungeonRoom> getRooms() { return rooms; }
    public void setRooms(List<DungeonRoom> rooms) { this.rooms = Checks.list(rooms, MAX_ROOMS, "rooms"); }

    public List<DungeonPerson> getPeople() { return people; }
    public void setPeople(List<DungeonPerson> people) { this.people = Checks.list(people, MAX_PEOPLE, "people"); }

    public List<DungeonDifficulty> getDifficulties() { return difficulties; }
    public void setDifficulties(List<DungeonDifficulty> difficulties) {
        this.difficulties = Checks.list(difficulties, MAX_DIFFICULTIES, "difficulties");
    }

    public EventGrowth getGrowth() { return growth; }
    public void setGrowth(EventGrowth growth) { this.growth = growth == null ? new EventGrowth() : growth; }

    public Map<RegionRule, RegionRule.Decision> getRules() { return rules; }
    public void setRules(Map<RegionRule, RegionRule.Decision> rules) {
        this.rules = new EnumMap<>(RegionRule.class);
        if (rules != null) rules.forEach((rule, said) -> { if (rule != null && said != null) this.rules.put(rule, said); });
    }

    public DungeonSpot getChest() { return chest; }
    public void setChest(DungeonSpot chest) { this.chest = chest; }

    public List<QuestReward> getRewards() { return rewards; }
    public void setRewards(List<QuestReward> rewards) { this.rewards = Checks.list(rewards, MAX_REWARDS, "rewards"); }

    public List<QuestReward> getRandomRewards() { return randomRewards; }
    public void setRandomRewards(List<QuestReward> rewards) {
        this.randomRewards = Checks.list(rewards, MAX_REWARDS, "randomRewards");
    }

    public int getChests() { return chests; }
    public void setChests(int chests) { this.chests = Checks.number(chests, 0, MAX_CHESTS, "chests"); }

    public BoardReset getReset() { return reset; }
    public void setReset(BoardReset reset) { this.reset = reset == null ? BoardReset.DAILY : reset; }

    public boolean isPlayWithoutChests() { return playWithoutChests; }
    public void setPlayWithoutChests(boolean allowed) { this.playWithoutChests = allowed; }

    public EventMoment getStarted() { return started; }
    public void setStarted(EventMoment started) { this.started = started == null ? new EventMoment() : started; }

    public EventMoment getWon() { return won; }
    public void setWon(EventMoment won) { this.won = won == null ? new EventMoment() : won; }

    public EventMoment getLost() { return lost; }
    public void setLost(EventMoment lost) { this.lost = lost == null ? new EventMoment() : lost; }
}
