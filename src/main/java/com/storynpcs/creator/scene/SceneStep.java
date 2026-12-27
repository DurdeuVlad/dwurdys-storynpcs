package com.storynpcs.creator.scene;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.domain.npc.NpcInventory;

import java.util.Arrays;
import java.util.Locale;

/**
 * Something an NPC does at a moment of a scene.
 *
 * @param atSeconds counted from the start of the scene
 * @param npc       who does it: every loaded NPC with this id, or the scene's own participant
 *                  made from the template with this id
 * @param value     what the action needs, see {@link Action}
 * @param slot      only for {@link Action#EQUIP}
 * @param itemData  only for {@link Action#EQUIP}: item components as JSON
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SceneStep(
        @JsonProperty double atSeconds,
        @JsonProperty(required = true) NamespacedId npc,
        @JsonProperty(value = "do", required = true) Action action,
        @JsonProperty String value,
        @JsonProperty NpcInventory.ItemSlot slot,
        @JsonProperty String itemData) {

    /** Stands for the nearest player where an NPC could be named. */
    public static final String PLAYER = "player";
    /** Ends following or attacking, and empties a hand. */
    public static final String NOTHING = "none";
    public static final int MAX_VALUE = 1024;
    public static final double MAX_SECONDS = 3_600;

    public enum Action {
        /** The line; {@code @npc} and {@code @player} become names. */
        SAY,
        /** "x y z", where ~ counts from where the NPC stands. This is its place from then on. */
        WALK,
        /** Like {@link #WALK}, but at once. */
        TELEPORT,
        /** A direction from -180 to 180, a place "x y z", the id of an NPC, or "player". */
        LOOK,
        /** Name of an animation, and after a space how many seconds it lasts: "wave 3". */
        ANIMATE,
        /** NORMAL, SITTING, LYING, SNEAKING, DANCING or AIMING. */
        POSE,
        /** Id of the item for {@code slot}, or "none". */
        EQUIP,
        /** Id of the faction it belongs to from then on. */
        FACTION,
        /** Walking speed; 0.25 is normal. */
        SPEED,
        /** Size from 1 to 30; 5 is normal. */
        SIZE,
        /** Id of an NPC, "player", or "none" to stop. */
        FOLLOW,
        /** Id of an NPC, "player", or "none" to stop. */
        ATTACK,
        /** A command, run by the NPC where it stands. {@code %player%} is whoever the scene is played for, each of them in turn. */
        COMMAND,
        /** Everything as it was before its first scene, the place included. */
        RESET;

        @JsonCreator
        public static Action fromString(String value) {
            return value == null ? null : valueOf(value.trim().toUpperCase(Locale.ROOT));
        }
    }

    public String text() {
        return value == null ? "" : value.trim();
    }

    /** Whether it is a command that runs once for each player for whom the scene is played. */
    @JsonIgnore
    public boolean isForEachPlayer() {
        return action == Action.COMMAND && text().contains("%player%");
    }

    public long tick() {
        return Math.round(atSeconds * 20);
    }

    /** What is wrong with it, or {@code null}. */
    public String problem() {
        if (npc == null) return "needs an 'npc'";
        if (action == null) return "needs a 'do'";
        if (!(atSeconds >= 0 && atSeconds <= MAX_SECONDS)) return "atSeconds must be from 0 to " + (int) MAX_SECONDS;
        String text = text();
        if (text.length() > MAX_VALUE) return "its value is longer than " + MAX_VALUE + " characters";
        boolean nobody = text.equalsIgnoreCase(NOTHING) || text.equalsIgnoreCase(PLAYER);
        return switch (action) {
            case SAY, ANIMATE, COMMAND -> text.isEmpty() ? action + " needs a value" : null;
            case WALK, TELEPORT -> place(text, 0, 0, 0) == null ? action + " needs a place such as \"10 64 -5\" or \"~3 ~ ~\"" : null;
            case LOOK -> !nobody && direction(text) == null && place(text, 0, 0, 0) == null && !isId(text)
                    ? "LOOK needs a direction, a place, an NPC or \"player\"" : null;
            case POSE -> pose() == null ? "POSE needs one of " + Arrays.toString(NpcAi.AnimationStance.values()) : null;
            case EQUIP -> slot == null ? "EQUIP needs a 'slot'"
                    : !text.isEmpty() && !nobody && !isId(text) ? "EQUIP needs the id of an item, or \"none\"" : null;
            case FACTION -> isId(text) ? null : "FACTION needs the id of a faction";
            case SPEED -> number(0, 5) == null ? "SPEED needs a number from 0 to 5" : null;
            case SIZE -> number(1, 30) == null ? "SIZE needs a number from 1 to 30" : null;
            case FOLLOW, ATTACK -> nobody || isId(text) ? null : action + " needs an NPC, \"player\" or \"none\"";
            case RESET -> null;
        };
    }

    public NpcAi.AnimationStance pose() {
        try {
            return NpcAi.AnimationStance.valueOf(text().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }

    public Double number(double least, double most) {
        try {
            double number = Double.parseDouble(text());
            return number >= least && number <= most ? number : null;
        } catch (NumberFormatException none) {
            return null;
        }
    }

    private static Float direction(String text) {
        try {
            float yaw = Float.parseFloat(text);
            return Float.isFinite(yaw) ? yaw : null;
        } catch (NumberFormatException none) {
            return null;
        }
    }

    public Float direction() {
        return direction(text());
    }

    /** The place that {@link #value} names, seen from x, y, z; {@code null} if it names none. */
    public double[] place(double x, double y, double z) {
        return place(text(), x, y, z);
    }

    private static double[] place(String text, double x, double y, double z) {
        String[] parts = text.split("\\s+");
        if (parts.length != 3) return null;
        double[] from = {x, y, z};
        double[] place = new double[3];
        try {
            for (int i = 0; i < 3; i++) {
                boolean relative = parts[i].startsWith("~");
                String number = relative ? parts[i].substring(1) : parts[i];
                place[i] = number.isEmpty() && relative ? 0 : Double.parseDouble(number);
                if (relative) place[i] += from[i];
                // As in commands: a whole number means the middle of the block.
                else if (i != 1 && number.indexOf('.') < 0) place[i] += 0.5;
                if (!Double.isFinite(place[i]) || Math.abs(place[i]) > 30_000_000) return null;
            }
        } catch (NumberFormatException none) {
            return null;
        }
        return place;
    }

    private static boolean isId(String text) {
        try {
            return text.indexOf(':') > 0 && NamespacedId.of(text) != null;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }
}
