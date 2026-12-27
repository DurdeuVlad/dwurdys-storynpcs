package com.storynpcs.domain.site;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dialogue.DialogueGraphValidator;
import com.storynpcs.domain.region.RegionArea;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * A place that does not look the same to everybody, such as a village that is burned down for one player
 * and rebuilt for another. What stands in the world is one version; each {@link Look} is one more.
 */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class Site {

    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_NAME = 48;
    public static final int MAX_LOOKS = 16;
    /** As many blocks as a schematic can have. */
    public static final int MAX_BLOCKS = 1_048_576;
    public static final int MAX_SIDE = 512;

    @JsonProperty(required = true)
    private NamespacedId id;

    @JsonProperty
    @JsonInclude(JsonInclude.Include.ALWAYS)
    private int schemaVersion = SCHEMA_VERSION;

    @JsonProperty(required = true)
    private String name = "";

    @JsonProperty
    private NamespacedId dimension = NamespacedId.of("minecraft:overworld");

    /** Which blocks can look different. */
    @JsonProperty(required = true)
    private RegionArea area;

    /** The first look whose conditions a player meets is the one they see. */
    @JsonProperty
    private List<Look> looks = new ArrayList<>();

    /** Whether the members of a party see what its leader sees. */
    @JsonProperty
    private boolean followLeader;

    /** Whether the screen goes black for a moment when the place changes around a player. */
    @JsonProperty
    private boolean fade = true;

    @JsonProperty
    private boolean enabled = true;

    public Site() {}

    public Site(NamespacedId id, String name, NamespacedId dimension, RegionArea area) {
        this.id = id;
        setName(name);
        this.dimension = dimension;
        this.area = area;
    }

    public ValidationResult validate() {
        ValidationResult result = new ValidationResult();
        String where = "Site '" + id + "'";
        if (name.isBlank()) result.addError("SITE_NAME_MISSING", where + " has no name");
        if (area == null) {
            result.addError("SITE_AREA_MISSING", where + " has no area");
        } else if (blocks() > MAX_BLOCKS || side(area) > MAX_SIDE) {
            result.addError("SITE_TOO_LARGE", where + " has " + blocks() + " blocks; at most " + MAX_BLOCKS
                    + " are possible, and " + MAX_SIDE + " to each side");
        }
        Set<String> keys = new HashSet<>();
        for (int i = 0; i < looks.size(); i++) {
            Look look = looks.get(i);
            String which = where + " look " + (i + 1);
            if (!Look.isKey(look.getKey())) {
                result.addError("SITE_BAD_LOOK_KEY", which + " needs a key of small letters, digits, _ and -, and not '"
                        + Look.WORLD + "' or '" + Look.AUTO + "'");
            } else if (!keys.add(look.getKey())) {
                result.addError("SITE_LOOK_TWICE", where + " has the look '" + look.getKey() + "' twice");
            }
            for (DialogueCondition condition : look.getConditions()) {
                DialogueGraphValidator.checkCondition(result, which + " condition", condition, "SITE_BAD_CONDITION");
                if (condition.getType() == DialogueCondition.Type.SITE_LOOK) {
                    result.addError("SITE_BAD_CONDITION", which + " cannot depend on how a site looks");
                }
            }
        }
        return result;
    }

    private static int side(RegionArea area) {
        return Math.max(area.x2() - area.x1(), Math.max(area.y2() - area.y1(), area.z2() - area.z1())) + 1;
    }

    /** How many blocks it has. */
    public long blocks() {
        return area == null ? 0 : (area.x2() - area.x1() + 1L) * (area.y2() - area.y1() + 1L) * (area.z2() - area.z1() + 1L);
    }

    public Optional<Look> look(String key) {
        return looks.stream().filter(look -> look.getKey().equals(key)).findFirst();
    }

    /** Whether the word is one of its looks, or the world as it is. */
    public boolean knows(String key) { return Look.WORLD.equals(key) || look(key).isPresent(); }

    /** The word people read for what is seen. */
    @JsonIgnore
    public String shownName(String key) { return look(key).map(Look::getShownName).orElse(key); }

    public NamespacedId getId() { return id; }
    public void setId(NamespacedId id) { this.id = id; }

    public int getSchemaVersion() { return schemaVersion; }
    public void setSchemaVersion(int schemaVersion) { this.schemaVersion = schemaVersion; }

    public String getName() { return name; }
    public void setName(String name) { this.name = text(name, MAX_NAME, "name"); }

    public NamespacedId getDimension() { return dimension; }
    public void setDimension(NamespacedId dimension) {
        this.dimension = dimension == null ? NamespacedId.of("minecraft:overworld") : dimension;
    }

    public RegionArea getArea() { return area; }
    public void setArea(RegionArea area) { this.area = area; }

    public List<Look> getLooks() { return looks; }
    public void setLooks(List<Look> looks) {
        if (looks != null && looks.size() > MAX_LOOKS) {
            throw new IllegalArgumentException("a site has at most " + MAX_LOOKS + " looks");
        }
        this.looks = looks == null ? new ArrayList<>() : new ArrayList<>(looks);
    }

    public boolean isFollowLeader() { return followLeader; }
    public void setFollowLeader(boolean followLeader) { this.followLeader = followLeader; }

    public boolean isFade() { return fade; }
    public void setFade(boolean fade) { this.fade = fade; }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    static String text(String value, int most, String field) {
        if (value != null && value.length() > most) {
            throw new IllegalArgumentException(field + " has at most " + most + " characters");
        }
        return value == null ? "" : value;
    }
}
