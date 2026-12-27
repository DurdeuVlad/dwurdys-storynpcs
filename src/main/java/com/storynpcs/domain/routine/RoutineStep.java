package com.storynpcs.domain.routine;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.ai.WaypointPath;
import com.storynpcs.domain.animation.AnimationMoment;
import com.storynpcs.domain.boss.BossLook;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDefinitionSerde;
import com.storynpcs.domain.npc.NpcInventory.ItemSlot;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.domain.npc.NpcVoice;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * One part of the day of an NPC. It lasts until the next one begins. Whatever is not named stays as
 * it is in the rest of the file.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public class RoutineStep {

    public enum Weather { ANY, CLEAR, RAIN }

    public static final int MAX_RADIUS = 64;
    /** A search for a seat or a bed looks at every block in reach. */
    public static final int MAX_SEARCH = 16;
    public static final int USUAL_SEARCH = 4;
    public static final double MIN_SPEED = 0.2;
    public static final double MAX_SPEED = 3;
    public static final int MAX_DAY = 7;

    private String at = "08:00";
    @JsonProperty("do")
    private Activity activity = Activity.WORK;
    private RoutinePlace place;
    private Integer radius;
    private WaypointPath path;
    private Double speed;
    private Weather weather;
    private List<Integer> days = new ArrayList<>();
    private Boolean services;
    private Boolean talk;
    private String refusal;
    private String say;
    private List<String> lines = new ArrayList<>();
    private NamespacedId dialogueId;
    private NamespacedId animation;
    private BossLook look;

    public RoutineStep() {}

    public RoutineStep(String at, Activity activity) {
        this.at = at;
        this.activity = activity;
    }

    /** When it begins by the clock of the game, such as "08:00". */
    public String getAt() { return at; }
    public void setAt(String at) { this.at = at; }
    public Activity getActivity() { return activity; }
    public void setActivity(Activity activity) { this.activity = activity; }
    /** Null for the NPC's own place, where it was set down. */
    public RoutinePlace getPlace() { return place; }
    public void setPlace(RoutinePlace place) { this.place = place; }
    /** WANDER: how far it strolls. SIT and SLEEP: how far away the seat or bed may be. */
    public Integer getRadius() { return radius; }
    public void setRadius(Integer radius) { this.radius = radius; }
    /** PATROL: the points; empty for the path of the NPC. */
    public WaypointPath getPath() { return path; }
    public void setPath(WaypointPath path) { this.path = path; }
    /** How fast it walks there; 1 is as usual. */
    public Double getSpeed() { return speed; }
    public void setSpeed(Double speed) { this.speed = speed; }
    public Weather getWeather() { return weather; }
    public void setWeather(Weather weather) { this.weather = weather; }
    /** Days of a week in the game, 1 to 7; empty for every day. */
    public List<Integer> getDays() { return days; }
    public void setDays(List<Integer> days) {
        this.days = days == null ? new ArrayList<>() : new ArrayList<>(days.stream().distinct().sorted(
                java.util.Comparator.nullsFirst(java.util.Comparator.naturalOrder())).toList());
    }
    /** Whether its shop and other services are open; null for the usual of the activity. */
    public Boolean getServices() { return services; }
    public void setServices(Boolean services) { this.services = services; }
    /** Whether players can talk to it; null for the usual of the activity. */
    public Boolean getTalk() { return talk; }
    public void setTalk(Boolean talk) { this.talk = talk; }
    /** What it answers when it does not talk or its services are closed. */
    public String getRefusal() { return refusal; }
    public void setRefusal(String refusal) { this.refusal = refusal; }
    /** What it says when this part of the day begins. */
    public String getSay() { return say; }
    public void setSay(String say) { this.say = say; }
    /** What it says now and then, instead of the usual lines. */
    public List<String> getLines() { return lines; }
    public void setLines(List<String> lines) { this.lines = lines == null ? new ArrayList<>() : new ArrayList<>(lines); }
    /** A conversation for this part of the day; the usual ones follow when it is not available. */
    public NamespacedId getDialogueId() { return dialogueId; }
    public void setDialogueId(NamespacedId dialogueId) { this.dialogueId = dialogueId; }
    /** Plays while it is there. */
    public NamespacedId getAnimation() { return animation; }
    public void setAnimation(NamespacedId animation) { this.animation = animation; }
    public BossLook getLook() { return look; }
    public void setLook(BossLook look) { this.look = look; }

    // ---- what counts ----

    public boolean offersServices() { return services != null ? services : !activity.rests(); }

    public boolean talks() { return talk != null ? talk : activity != Activity.SLEEP; }

    public double pace() { return speed == null ? 1 : speed; }

    /** How far from its place it may look for a seat or a bed. */
    public int search() { return Math.min(MAX_SEARCH, radius == null ? USUAL_SEARCH : radius); }

    /** The tick of the day at which it begins. */
    public int tick() { return GameClock.parse(at).map(GameClock::tick).orElse(0); }

    boolean isSpecial() { return weather != null && weather != Weather.ANY || !days.isEmpty(); }

    boolean fits(boolean rain) {
        return weather == null || weather == Weather.ANY || (weather == Weather.RAIN) == rain;
    }

    boolean isOn(long day) { return days.isEmpty() || days.contains((int) Math.floorMod(day, (long) MAX_DAY) + 1); }

    /** How the NPC moves in this part of the day once it is there. */
    public NpcAi.MovementType movement(NpcDefinition npc) {
        return switch (activity) {
            case WORK -> npc.getAi() == null || npc.getAi().getMovementType() == null
                    ? NpcAi.MovementType.STANDING : npc.getAi().getMovementType();
            case WANDER -> NpcAi.MovementType.WANDERING;
            case PATROL -> NpcAi.MovementType.PATHING;
            case STAND, SIT, SLEEP -> NpcAi.MovementType.STANDING;
        };
    }

    /**
     * A copy of the NPC as it is during this part of the day.
     *
     * @param there whether it has arrived; on the way it only walks
     */
    public NpcDefinition playedBy(NpcDefinition npc, boolean there) {
        NpcDefinition played = NpcDefinitionSerde.fromJson(NpcDefinitionSerde.toJson(npc)).orElse(npc);
        if (played == npc) return npc;
        if (activity == Activity.SLEEP && there && played.getInventory() != null) { // nobody takes a sword to bed
            Map<ItemSlot, NpcItemStack> worn = new EnumMap<>(ItemSlot.class);
            worn.putAll(played.getInventory().getEquipment());
            worn.remove(ItemSlot.RIGHT_HAND);
            worn.remove(ItemSlot.LEFT_HAND);
            played.getInventory().setEquipment(worn);
        }
        if (look != null) played = look.wornBy(played);
        if (played.getAi() == null) played.setAi(new NpcAi());
        NpcAi ai = played.getAi();
        NpcAi.MovementType movement = movement(npc);
        // A path has no single place to arrive at.
        ai.setMovementType(there || movement == NpcAi.MovementType.PATHING ? movement : NpcAi.MovementType.STANDING);
        ai.setAnimationStance(there ? stance(ai.getAnimationStance()) : NpcAi.AnimationStance.NORMAL);
        if (activity == Activity.WANDER && radius != null) ai.setWalkingRange(radius);
        if (activity == Activity.PATROL && path != null && path.size() > 0) ai.setWaypointPath(path);
        if (activity.staysPut()) {
            ai.setSeekShade(false);
            ai.setShelterIndoors(false);
        }
        if (activity == Activity.SLEEP && there) {
            ai.setAttackOnSight(false);
            ai.setWatchClosest(false);
        }
        if (!lines.isEmpty() || activity == Activity.SLEEP && there) {
            if (played.getVoice() == null) played.setVoice(new NpcVoice());
            played.getVoice().setLinesFor(NpcVoice.Moment.IDLE, lines); // nobody chats in their sleep
        }
        if (animation != null && there && played.getDisplay() != null) {
            played.getDisplay().setAnimation(AnimationMoment.STANDING, animation);
        }
        if (dialogueId != null) {
            List<NamespacedId> others = new ArrayList<>(played.getDialogues());
            others.remove(dialogueId);
            played.setDialogueId(dialogueId);
            played.setMoreDialogues(others);
        }
        return played;
    }

    private NpcAi.AnimationStance stance(NpcAi.AnimationStance usual) {
        return switch (activity) {
            case SIT -> NpcAi.AnimationStance.SITTING;
            case SLEEP -> NpcAi.AnimationStance.LYING;
            case STAND -> NpcAi.AnimationStance.NORMAL;
            case WANDER, PATROL -> usual == NpcAi.AnimationStance.SITTING || usual == NpcAi.AnimationStance.LYING
                    ? NpcAi.AnimationStance.NORMAL : usual;
            case WORK -> usual;
        };
    }

    /** @throws RuntimeException with what is wrong */
    void validate(int number) {
        String where = "step " + number;
        if (GameClock.parse(at).isEmpty()) {
            throw new IllegalStateException(where + " needs a time in 'at', such as \"18:30\", and has \"" + at + "\"");
        }
        if (activity == null) throw new IllegalStateException(where + " needs something to do in 'do', such as WORK or SLEEP");
        if (place != null) place.validate(where);
        int most = activity.rests() ? MAX_SEARCH : MAX_RADIUS;
        if (radius != null && (radius < 0 || radius > most)) {
            throw new IllegalStateException(where + ": radius must be between 0 and " + most);
        }
        if (speed != null && !(speed >= MIN_SPEED && speed <= MAX_SPEED)) {
            throw new IllegalStateException(where + ": speed must be between " + MIN_SPEED + " and " + MAX_SPEED);
        }
        for (Integer day : days) {
            if (day == null || day < 1 || day > MAX_DAY) {
                throw new IllegalStateException(where + ": days are numbers from 1 to " + MAX_DAY);
            }
        }
        for (String text : new String[] {refusal, say}) {
            if (text != null && text.length() > NpcVoice.MAX_LINE_LENGTH) {
                throw new IllegalStateException(where + " has a line longer than " + NpcVoice.MAX_LINE_LENGTH + " characters");
            }
        }
        new NpcVoice().setLinesFor(NpcVoice.Moment.IDLE, lines);
        if (look != null) look.validate();
    }
}
