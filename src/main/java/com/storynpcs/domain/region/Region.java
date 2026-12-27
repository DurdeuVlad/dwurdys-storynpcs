package com.storynpcs.domain.region;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.level.LevelRange;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A named part of the world: what players see when they come in, how strong its NPCs are, and what
 * is allowed there. Regions may overlap; the one with the higher priority decides, and of equal
 * ones the smaller one, so that a village inside a forest needs no priority.
 */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class Region {

    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_AREAS = 64;
    public static final int MAX_NAME = 64;
    public static final int MAX_MESSAGE = 256;
    public static final int MAX_CONDITIONS = 16;
    public static final int MAX_FOUND_XP = 1_000_000;
    public static final int MAX_PRIORITY = 1000;
    public static final int DEFAULT_COLOR = 0xFFD37F;
    /** For {@link #getMinLevel} and {@link #getEnterLevel}. */
    public static final int NO_LEVEL = 0;

    @JsonProperty(required = true)
    private NamespacedId id;

    @JsonProperty
    @JsonInclude(JsonInclude.Include.ALWAYS)
    private int schemaVersion = SCHEMA_VERSION;

    @JsonProperty(required = true)
    private String name = "";

    /** A smaller line below the name. */
    @JsonProperty
    private String subtitle = "";

    @JsonProperty
    private int color = DEFAULT_COLOR;

    @JsonProperty
    private boolean enabled = true;

    @JsonProperty
    @JsonInclude(JsonInclude.Include.ALWAYS)
    private NamespacedId dimension = NamespacedId.of("minecraft:overworld");

    @JsonProperty
    private List<RegionArea> areas = new ArrayList<>();

    /** Everywhere in the dimension; its areas then do not matter. */
    @JsonProperty
    private boolean wholeDimension;

    @JsonProperty
    private int priority;

    /** The levels of NPCs that take theirs from the region; 0 when it has none. */
    @JsonProperty
    private int minLevel = NO_LEVEL;

    @JsonProperty
    private int maxLevel = NO_LEVEL;

    // ---- coming and going ----

    /** Whether its name appears on the screen. */
    @JsonProperty
    private boolean showName = true;

    @JsonProperty
    private String enterMessage = "";

    @JsonProperty
    private String leaveMessage = "";

    @JsonProperty
    private String enterSound = "";

    @JsonProperty
    private String music = "";

    /** Whether it counts as found when a player is there for the first time. */
    @JsonProperty
    private boolean discoverable = true;

    @JsonProperty
    private int foundXp;

    // ---- who may enter ----

    @JsonProperty
    private int enterLevel = NO_LEVEL;

    @JsonProperty
    private List<DialogueCondition> enterConditions = new ArrayList<>();

    /** What those hear who may not; blank for a sentence that says what is missing. */
    @JsonProperty
    private String closedMessage = "";

    @JsonProperty
    private Map<RegionRule, RegionRule.Decision> rules = new EnumMap<>(RegionRule.class);

    public Region() {}

    public Region(NamespacedId id, String name) {
        this.id = id;
        setName(name);
    }

    // ---- what it means ----

    /** Whether it has a block of the world; the dimension is not asked. */
    public boolean contains(int x, int y, int z) {
        return wholeDimension || areas.stream().anyMatch(area -> area.contains(x, y, z));
    }

    public boolean touchesChunk(int chunkX, int chunkZ) {
        return wholeDimension || areas.stream().anyMatch(area -> area.touchesChunk(chunkX, chunkZ));
    }

    @JsonIgnore
    public double getVolume() {
        return wholeDimension ? Double.MAX_VALUE : areas.stream().mapToDouble(RegionArea::volume).sum();
    }

    /** The levels here; with only one of the two numbers it is that one level. */
    @JsonIgnore
    public Optional<LevelRange> getLevels() {
        int low = minLevel == NO_LEVEL ? maxLevel : minLevel;
        return low == NO_LEVEL ? Optional.empty() : Optional.of(new LevelRange(low, Math.max(low, maxLevel)));
    }

    @JsonIgnore
    public boolean isRestricted() { return enterLevel != NO_LEVEL || !enterConditions.isEmpty(); }

    public Optional<RegionRule.Decision> decision(RegionRule rule) { return Optional.ofNullable(rules.get(rule)); }

    public ValidationResult validate() {
        ValidationResult result = ValidationResult.valid();
        if (name.isBlank()) result.addError("REGION_WITHOUT_NAME", "Region '" + id + "' needs a 'name'");
        if (!wholeDimension && areas.isEmpty()) {
            result.addError("REGION_WITHOUT_AREA", "Region '" + id
                    + "' needs at least one entry in 'areas', or 'wholeDimension: true'");
        }
        if (minLevel != NO_LEVEL && maxLevel != NO_LEVEL && minLevel > maxLevel) {
            result.addError("REGION_LEVELS_REVERSED", "Region '" + id + "' has a minLevel above its maxLevel");
        }
        return result;
    }

    // ---- fields ----

    public NamespacedId getId() { return id; }
    public void setId(NamespacedId id) { this.id = id; }

    public int getSchemaVersion() { return schemaVersion; }
    public void setSchemaVersion(int schemaVersion) { this.schemaVersion = schemaVersion; }

    public String getName() { return name; }
    public void setName(String name) { this.name = text(name, MAX_NAME, "name"); }

    public String getSubtitle() { return subtitle; }
    public void setSubtitle(String subtitle) { this.subtitle = text(subtitle, MAX_NAME, "subtitle"); }

    public int getColor() { return color; }
    public void setColor(int color) { this.color = color & 0xFFFFFF; }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public NamespacedId getDimension() { return dimension; }
    public void setDimension(NamespacedId dimension) {
        this.dimension = dimension == null ? NamespacedId.of("minecraft:overworld") : dimension;
    }

    public List<RegionArea> getAreas() { return areas; }
    public void setAreas(List<RegionArea> areas) {
        if (areas != null && areas.size() > MAX_AREAS) {
            throw new IllegalArgumentException("a region has at most " + MAX_AREAS + " areas");
        }
        this.areas = areas == null ? new ArrayList<>() : new ArrayList<>(areas);
        this.areas.removeIf(java.util.Objects::isNull);
    }

    public boolean isWholeDimension() { return wholeDimension; }
    public void setWholeDimension(boolean wholeDimension) { this.wholeDimension = wholeDimension; }

    public int getPriority() { return priority; }
    public void setPriority(int priority) {
        this.priority = number(priority, -MAX_PRIORITY, MAX_PRIORITY, "priority");
    }

    public int getMinLevel() { return minLevel; }
    public void setMinLevel(int minLevel) { this.minLevel = number(minLevel, NO_LEVEL, LevelRange.HIGHEST, "minLevel"); }

    public int getMaxLevel() { return maxLevel; }
    public void setMaxLevel(int maxLevel) { this.maxLevel = number(maxLevel, NO_LEVEL, LevelRange.HIGHEST, "maxLevel"); }

    public boolean isShowName() { return showName; }
    public void setShowName(boolean showName) { this.showName = showName; }

    public String getEnterMessage() { return enterMessage; }
    public void setEnterMessage(String message) { this.enterMessage = text(message, MAX_MESSAGE, "enterMessage"); }

    public String getLeaveMessage() { return leaveMessage; }
    public void setLeaveMessage(String message) { this.leaveMessage = text(message, MAX_MESSAGE, "leaveMessage"); }

    public String getEnterSound() { return enterSound; }
    public void setEnterSound(String sound) { this.enterSound = text(sound, MAX_MESSAGE, "enterSound"); }

    public String getMusic() { return music; }
    public void setMusic(String music) { this.music = text(music, MAX_MESSAGE, "music"); }

    public boolean isDiscoverable() { return discoverable; }
    public void setDiscoverable(boolean discoverable) { this.discoverable = discoverable; }

    public int getFoundXp() { return foundXp; }
    public void setFoundXp(int foundXp) { this.foundXp = number(foundXp, 0, MAX_FOUND_XP, "foundXp"); }

    public int getEnterLevel() { return enterLevel; }
    public void setEnterLevel(int level) { this.enterLevel = number(level, NO_LEVEL, LevelRange.HIGHEST, "enterLevel"); }

    public List<DialogueCondition> getEnterConditions() { return enterConditions; }
    public void setEnterConditions(List<DialogueCondition> conditions) {
        if (conditions != null && conditions.size() > MAX_CONDITIONS) {
            throw new IllegalArgumentException("a region has at most " + MAX_CONDITIONS + " conditions");
        }
        this.enterConditions = conditions == null ? new ArrayList<>() : new ArrayList<>(conditions);
    }

    public String getClosedMessage() { return closedMessage; }
    public void setClosedMessage(String message) { this.closedMessage = text(message, MAX_MESSAGE, "closedMessage"); }

    public Map<RegionRule, RegionRule.Decision> getRules() { return rules; }
    public void setRules(Map<RegionRule, RegionRule.Decision> rules) {
        this.rules = new EnumMap<>(RegionRule.class);
        if (rules != null) rules.forEach(this::setRule);
    }

    /** @param decision null to leave it as everywhere else */
    public void setRule(RegionRule rule, RegionRule.Decision decision) {
        if (decision == null) rules.remove(rule); else rules.put(rule, decision);
    }

    private static String text(String value, int most, String field) {
        if (value != null && value.length() > most) {
            throw new IllegalArgumentException(field + " has at most " + most + " characters");
        }
        return value == null ? "" : value;
    }

    private static int number(int value, int least, int most, String field) {
        if (value < least || value > most) {
            throw new IllegalArgumentException(field + " must be between " + least + " and " + most);
        }
        return value;
    }
}
