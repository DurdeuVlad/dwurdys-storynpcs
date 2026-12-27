package com.storynpcs.domain.worldevent;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.quest.QuestReward;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Something that happens in the world whether or not anybody asked for it: a raid, an invasion, a
 * caravan, a world boss. It begins by itself, has one or more stages with a goal that everybody
 * nearby shares, and changes something when it is won or lost.
 */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class WorldEvent {

    /** Of the bar at the top of the screen. */
    public enum Color { PINK, BLUE, RED, GREEN, YELLOW, PURPLE, WHITE }

    /** Who reads in the chat that it begins and how it ends. Who takes part always sees it. */
    public enum Audience { EVERYONE, DIMENSION, NEARBY }

    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_NAME = 64;
    public static final int MAX_TEXT = 256;
    public static final int MAX_STAGES = 32;
    public static final int MAX_STARTS = 16;
    public static final int MAX_CALENDAR = 32;
    public static final int MAX_CONDITIONS = 16;
    public static final int MAX_REWARDS = 32;
    public static final int MAX_PROTECTED = 16;
    public static final int MAX_ALIVE = 200;

    @JsonProperty(required = true)
    private NamespacedId id;

    @JsonProperty
    @JsonInclude(JsonInclude.Include.ALWAYS)
    private int schemaVersion = SCHEMA_VERSION;

    @JsonProperty(required = true)
    private String name = "";

    /** What the journal tells about it. */
    @JsonProperty
    private String about = "";

    /** The journal does not say when it comes, only that it is there. */
    @JsonProperty
    private boolean secret;

    @JsonProperty
    private Color color = Color.RED;

    /** While false it neither begins by itself nor shows in the calendar. */
    @JsonProperty
    private boolean enabled = true;

    @JsonProperty
    @JsonInclude(JsonInclude.Include.ALWAYS)
    private EventPlace place = new EventPlace();

    @JsonProperty
    private Audience announceTo = Audience.EVERYONE;

    // ---- when ----

    /** Any one of them begins it. Without any, only a command or another event does. */
    @JsonProperty
    private List<EventStart> starts = new ArrayList<>();

    /** It begins by itself only on these days; empty for the whole year. */
    @JsonProperty
    private List<CalendarDays> calendar = new ArrayList<>();

    /** So many players have to be online who meet the {@link #conditions}. */
    @JsonProperty
    private int minPlayers = 1;

    @JsonProperty
    private List<DialogueCondition> conditions = new ArrayList<>();

    /** So long after its end it does not begin again by itself. */
    @JsonProperty
    private int cooldownMinutes;

    // ---- what ----

    @JsonProperty
    @JsonInclude(JsonInclude.Include.ALWAYS)
    private List<EventStage> stages = new ArrayList<>();

    /** NPCs who must not be beaten. One that is not in the place already comes with the event. */
    @JsonProperty
    private List<NamespacedId> protect = new ArrayList<>();

    /** The event is lost when it is not over after so long. */
    @JsonProperty
    private int minutes = 20;

    /** It ends when nobody has been there for so long; 0 when it goes on until its time is over. */
    @JsonProperty
    private int emptySeconds;

    /** Whether it is lost when nobody came. Otherwise it then ends without a result. */
    @JsonProperty
    private boolean lostWhenNobodyCame = true;

    @JsonProperty
    private EventGrowth growth = new EventGrowth();

    /** So many enemies at once; the others wait until there is room. */
    @JsonProperty
    private int maxAlive = 30;

    @JsonProperty
    private String music = "";

    // ---- what comes of it ----

    @JsonProperty
    private EventMoment started = new EventMoment();

    @JsonProperty
    private EventMoment won = new EventMoment();

    @JsonProperty
    private EventMoment lost = new EventMoment();

    /** For everybody who helped to win. */
    @JsonProperty
    private List<QuestReward> rewards = new ArrayList<>();

    /** On top, for those who helped the most. */
    @JsonProperty
    private List<QuestReward> bestRewards = new ArrayList<>();

    @JsonProperty
    private int bestPlayers = 3;

    /** For everybody who helped, although the event was lost. */
    @JsonProperty
    private List<QuestReward> lostRewards = new ArrayList<>();

    /** Null when the enemies leave after a lost event. */
    @JsonProperty
    private EventOccupation occupation;

    public WorldEvent() {}

    public WorldEvent(NamespacedId id, String name) {
        this.id = id;
        setName(name);
    }

    /** A small raid that works at once, to change from there. */
    public void startAsRaid(NamespacedId dimension, EventPoint at) {
        place.setDimension(dimension);
        place.setAt(at);
        EventStage stage = new EventStage();
        stage.setEnemies(List.of(new EventSquad(NamespacedId.of("minecraft:husk"), 6)));
        setStages(List.of(stage));
        setRewards(List.of(new QuestReward(QuestReward.Type.EXPERIENCE, "", 50)));
    }

    // ---- what it means ----

    public boolean isOpenOn(LocalDate day) {
        return calendar.isEmpty() || calendar.stream().anyMatch(days -> days.contains(day));
    }

    /** The holiday that a day belongs to. */
    public Optional<String> holidayOn(LocalDate day) {
        return calendar.stream().filter(days -> days.contains(day)).map(CalendarDays::name)
                .filter(name -> !name.isBlank()).findFirst();
    }

    /** Everything that the server runs by itself for this event. */
    @JsonIgnore
    public Stream<String> getAllCommands() {
        Stream<EventMoment> moments = Stream.of(started, won, lost);
        Stream<QuestReward> given = Stream.of(rewards, bestRewards, lostRewards).flatMap(List::stream);
        if (occupation != null) {
            moments = Stream.concat(moments, Stream.of(occupation.getFreed()));
            given = Stream.concat(given, occupation.getRewards().stream());
        }
        return Stream.concat(moments.flatMap(moment -> moment.getCommands().stream()),
                given.filter(reward -> reward.getType() == QuestReward.Type.COMMAND)
                        .map(reward -> String.valueOf(reward.getTarget())));
    }

    public ValidationResult validate() {
        ValidationResult result = ValidationResult.valid();
        String it = "Event '" + id + "' ";
        if (name.isBlank()) result.addError("EVENT_WITHOUT_NAME", it + "needs a 'name'");
        if (place.getRegion() == null && place.getAt() == null && !place.isNearPlayer()) {
            result.addError("EVENT_WITHOUT_PLACE", it
                    + "needs a 'place' with a 'region', with a spot in 'at', or with 'nearPlayer: true'");
        }
        for (int i = 0; i < starts.size(); i++) {
            String problem = starts.get(i).problem(place);
            if (problem != null) result.addError("EVENT_BAD_START", it + "start " + (i + 1) + " " + problem);
        }
        if (stages.isEmpty()) result.addError("EVENT_WITHOUT_STAGE", it + "needs at least one entry in 'stages'");
        for (int i = 0; i < stages.size(); i++) {
            String problem = stages.get(i).problem();
            if (problem == null && place.isNearPlayer() && stages.get(i).getGoal() == EventStage.Goal.ESCORT) {
                problem = "has a route, and so cannot be in an event that is each time somewhere else";
            }
            if (problem != null) result.addError("EVENT_BAD_STAGE", it + "stage " + (i + 1) + " " + problem);
        }
        if (occupation != null && occupation.getEnemies().stream().allMatch(squad -> squad.getId() == null)) {
            result.addError("EVENT_BAD_OCCUPATION", it + "has nobody in 'occupation.enemies' who holds the place");
        }
        checkRewards(result, it, "rewards", rewards);
        checkRewards(result, it, "bestRewards", bestRewards);
        checkRewards(result, it, "lostRewards", lostRewards);
        if (occupation != null) checkRewards(result, it, "occupation.rewards", occupation.getRewards());
        if (id != null && Stream.of(won, lost).anyMatch(moment -> id.equals(moment.getNext()))) {
            result.addError("EVENT_FOLLOWS_ITSELF", it + "cannot be its own 'next'; use 'starts' to repeat it");
        }
        return result;
    }

    private static void checkRewards(ValidationResult result, String it, String field, List<QuestReward> rewards) {
        for (int i = 0; i < rewards.size(); i++) {
            QuestReward reward = rewards.get(i);
            boolean needsTarget = reward.getType() != QuestReward.Type.EXPERIENCE;
            if (reward.getType() == null || needsTarget && (reward.getTarget() == null || reward.getTarget().isBlank())) {
                result.addError("EVENT_BAD_REWARD", it + field + " number " + (i + 1) + " needs a 'type' and a 'target'");
            } else if (reward.getAmount() < 1 && reward.getType() != QuestReward.Type.FACTION_POINTS) {
                result.addError("EVENT_BAD_REWARD", it + field + " number " + (i + 1) + " needs an 'amount' of at least 1");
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

    public boolean isSecret() { return secret; }
    public void setSecret(boolean secret) { this.secret = secret; }

    public Color getColor() { return color; }
    public void setColor(Color color) { this.color = color == null ? Color.RED : color; }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public Audience getAnnounceTo() { return announceTo; }
    public void setAnnounceTo(Audience announceTo) { this.announceTo = announceTo == null ? Audience.EVERYONE : announceTo; }

    public EventPlace getPlace() { return place; }
    public void setPlace(EventPlace place) { this.place = place == null ? new EventPlace() : place; }

    public List<EventStart> getStarts() { return starts; }
    public void setStarts(List<EventStart> starts) { this.starts = Checks.list(starts, MAX_STARTS, "starts"); }

    public List<CalendarDays> getCalendar() { return calendar; }
    public void setCalendar(List<CalendarDays> calendar) { this.calendar = Checks.list(calendar, MAX_CALENDAR, "calendar"); }

    public int getMinPlayers() { return minPlayers; }
    public void setMinPlayers(int players) { this.minPlayers = Checks.number(players, 1, 1000, "minPlayers"); }

    public List<DialogueCondition> getConditions() { return conditions; }
    public void setConditions(List<DialogueCondition> conditions) {
        this.conditions = Checks.list(conditions, MAX_CONDITIONS, "conditions");
    }

    public int getCooldownMinutes() { return cooldownMinutes; }
    public void setCooldownMinutes(int minutes) {
        this.cooldownMinutes = Checks.number(minutes, 0, EventStart.MAX_MINUTES, "cooldownMinutes");
    }

    public List<EventStage> getStages() { return stages; }
    public void setStages(List<EventStage> stages) { this.stages = Checks.list(stages, MAX_STAGES, "stages"); }

    public List<NamespacedId> getProtect() { return protect; }
    public void setProtect(List<NamespacedId> protect) { this.protect = Checks.list(protect, MAX_PROTECTED, "protect"); }

    public int getMinutes() { return minutes; }
    public void setMinutes(int minutes) { this.minutes = Checks.number(minutes, 1, 1440, "minutes"); }

    public int getEmptySeconds() { return emptySeconds; }
    public void setEmptySeconds(int seconds) {
        this.emptySeconds = Checks.number(seconds, 0, EventStage.MAX_SECONDS, "emptySeconds");
    }

    public boolean isLostWhenNobodyCame() { return lostWhenNobodyCame; }
    public void setLostWhenNobodyCame(boolean lost) { this.lostWhenNobodyCame = lost; }

    public EventGrowth getGrowth() { return growth; }
    public void setGrowth(EventGrowth growth) { this.growth = growth == null ? new EventGrowth() : growth; }

    public int getMaxAlive() { return maxAlive; }
    public void setMaxAlive(int most) { this.maxAlive = Checks.number(most, 1, MAX_ALIVE, "maxAlive"); }

    public String getMusic() { return music; }
    public void setMusic(String music) { this.music = Checks.text(music, MAX_TEXT, "music"); }

    public EventMoment getStarted() { return started; }
    public void setStarted(EventMoment started) { this.started = started == null ? new EventMoment() : started; }

    public EventMoment getWon() { return won; }
    public void setWon(EventMoment won) { this.won = won == null ? new EventMoment() : won; }

    public EventMoment getLost() { return lost; }
    public void setLost(EventMoment lost) { this.lost = lost == null ? new EventMoment() : lost; }

    public List<QuestReward> getRewards() { return rewards; }
    public void setRewards(List<QuestReward> rewards) { this.rewards = Checks.list(rewards, MAX_REWARDS, "rewards"); }

    public List<QuestReward> getBestRewards() { return bestRewards; }
    public void setBestRewards(List<QuestReward> rewards) {
        this.bestRewards = Checks.list(rewards, MAX_REWARDS, "bestRewards");
    }

    public int getBestPlayers() { return bestPlayers; }
    public void setBestPlayers(int players) { this.bestPlayers = Checks.number(players, 1, 100, "bestPlayers"); }

    public List<QuestReward> getLostRewards() { return lostRewards; }
    public void setLostRewards(List<QuestReward> rewards) {
        this.lostRewards = Checks.list(rewards, MAX_REWARDS, "lostRewards");
    }

    public EventOccupation getOccupation() { return occupation; }
    public void setOccupation(EventOccupation occupation) { this.occupation = occupation; }
}
