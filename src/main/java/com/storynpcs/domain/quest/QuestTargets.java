package com.storynpcs.domain.quest;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Reads the {@code target} of world-tracked quest objectives. Free of game
 * classes so every authored form is unit-testable.
 *
 * <p>Kill targets: an entity id ({@code minecraft:zombie}), an entity tag
 * ({@code #minecraft:skeletons}), an NPC definition id, or
 * {@code faction:<faction id>}.
 *
 * <p>Location targets: a transport location id, {@code x,y,z},
 * {@code x,y,z,radius}, either with a {@code dimension@} prefix,
 * {@code biome:<id or #tag>}, {@code structure:<id or #tag>},
 * {@code dimension:<id>}, or {@code place:<name>} for the quest location
 * blocks with that name, or {@code region:<region id>}.
 *
 * <p>Targets of steps about items and blocks: an id, a tag with {@code #} in front, or {@code *}
 * for any. A block to use can also be {@code x,y,z}, with or without a {@code dimension@}.
 */
public final class QuestTargets {

    public static final String FACTION_PREFIX = "faction:";
    public static final String PLACE_PREFIX = "place:";
    /** Any item or block. */
    public static final String ANY = "*";
    /** As the guide of an objective: no arrow leads there. */
    public static final String NO_GUIDE = "none";
    /** As the guide of an objective: the arrow leads to this NPC. */
    public static final String NPC_PREFIX = "npc:";
    public static final double DEFAULT_RADIUS = 8.0;
    public static final double MAX_RADIUS = 256.0;

    private QuestTargets() {}

    /** Whether a defeated entity counts for a kill objective. */
    public static boolean matchesKill(String target, String entityTypeId, Predicate<String> hasEntityTag,
                                      String npcDefinitionId, String npcFactionId) {
        if (target == null || target.isBlank()) return false;
        String t = target.trim();
        if (t.startsWith("#")) return hasEntityTag != null && hasEntityTag.test(namespaced(t.substring(1)));
        if (t.startsWith(FACTION_PREFIX)) {
            return npcFactionId != null && npcFactionId.equals(t.substring(FACTION_PREFIX.length()).trim());
        }
        String id = namespaced(t);
        return id.equals(entityTypeId) || id.equals(npcDefinitionId);
    }

    /** Whether an item or block is what an id, a tag or {@link #ANY} means. */
    public static boolean matchesThing(String target, String id, Predicate<String> hasTag) {
        if (target == null || target.isBlank()) return false;
        String t = target.trim();
        if (t.equals(ANY)) return true;
        return t.startsWith("#") ? hasTag.test(namespaced(t.substring(1))) : namespaced(t).equals(id);
    }

    /** Whether a step about an item can ever count. */
    public static boolean isThing(String target) {
        if (target == null) return false;
        String t = target.trim();
        return t.equals(ANY) || isId(namespaced(t.startsWith("#") ? t.substring(1) : t));
    }

    /** The one block that a step about using a block means; empty when it means a kind of block. */
    public static Optional<Place> blockAt(String target) {
        return target != null && target.indexOf(',') >= 0
                ? parsePlace(target).filter(place -> place.kind() == PlaceKind.COORDINATES) : Optional.empty();
    }

    /** Whether a step about using a block can ever count. */
    public static boolean isBlock(String target) { return blockAt(target).isPresent() || isThing(target); }

    /** Vanilla ids may omit the namespace, as they can in commands. */
    public static String namespaced(String id) {
        String s = id.trim().toLowerCase(Locale.ROOT);
        return s.indexOf(':') >= 0 ? s : "minecraft:" + s;
    }

    public enum PlaceKind { TRANSPORT_LOCATION, COORDINATES, BIOME, STRUCTURE, DIMENSION, QUEST_LOCATION, REGION }

    /**
     * A parsed location target. {@code id} is the location, biome, structure
     * or dimension id ({@code #} prefix kept for tags), or the name of quest
     * location blocks, which know their own size; coordinates use
     * {@code x/y/z/radius} and an optional {@code dimension}.
     */
    public record Place(PlaceKind kind, String id, String dimension,
                        double x, double y, double z, double radius) {
        public Place {
            Objects.requireNonNull(kind, "kind");
        }

        private static Place named(PlaceKind kind, String id) {
            return new Place(kind, id, null, 0, 0, 0, DEFAULT_RADIUS);
        }
    }

    /** Empty when the text is a description that no tracker can check. */
    public static Optional<Place> parsePlace(String target) {
        if (target == null || target.isBlank()) return Optional.empty();
        String t = target.trim();
        if (t.startsWith(PLACE_PREFIX)) {
            String name = t.substring(PLACE_PREFIX.length()).trim();
            return name.isEmpty() ? Optional.empty() : Optional.of(Place.named(PlaceKind.QUEST_LOCATION, name));
        }
        for (PlaceKind kind : new PlaceKind[]{PlaceKind.BIOME, PlaceKind.STRUCTURE, PlaceKind.DIMENSION,
                PlaceKind.REGION}) {
            String prefix = kind.name().toLowerCase(Locale.ROOT) + ":";
            if (t.startsWith(prefix)) {
                String id = t.substring(prefix.length()).trim();
                boolean tag = id.startsWith("#");
                String bare = tag ? id.substring(1) : id;
                if (!isId(namespaced(bare)) || tag && (kind == PlaceKind.DIMENSION || kind == PlaceKind.REGION)) return Optional.empty();
                return Optional.of(Place.named(kind, (tag ? "#" : "") + namespaced(bare)));
            }
        }
        if (t.indexOf(',') >= 0) return parseCoordinates(t);
        return isId(t) ? Optional.of(Place.named(PlaceKind.TRANSPORT_LOCATION, t)) : Optional.empty();
    }

    /** Whether an arrow can lead to what this guide says; blank and {@code none} are fine too. */
    public static boolean isGuide(String guide) {
        if (guide == null || guide.isBlank() || guide.trim().equals(NO_GUIDE)) return true;
        String t = guide.trim();
        if (t.startsWith(NPC_PREFIX)) return isId(t.substring(NPC_PREFIX.length()).trim());
        return isSpot(t);
    }

    /** Whether this is one place that can be found at once, unlike "any desert". */
    public static boolean isSpot(String target) {
        return parsePlace(target).filter(place -> place.kind() == PlaceKind.TRANSPORT_LOCATION
                || place.kind() == PlaceKind.COORDINATES || place.kind() == PlaceKind.QUEST_LOCATION
                || place.kind() == PlaceKind.REGION).isPresent();
    }

    private static Optional<Place> parseCoordinates(String t) {
        String dimension = null;
        int at = t.indexOf('@');
        if (at >= 0) {
            dimension = namespaced(t.substring(0, at));
            if (!isId(dimension)) return Optional.empty();
            t = t.substring(at + 1);
        }
        String[] parts = t.split(",", -1);
        if (parts.length < 3 || parts.length > 4) return Optional.empty();
        double[] n = new double[4];
        n[3] = DEFAULT_RADIUS;
        try {
            for (int i = 0; i < parts.length; i++) {
                n[i] = Double.parseDouble(parts[i].trim());
                if (!Double.isFinite(n[i])) return Optional.empty();
            }
        } catch (NumberFormatException notANumber) {
            return Optional.empty();
        }
        if (n[3] <= 0 || n[3] > MAX_RADIUS) return Optional.empty();
        return Optional.of(new Place(PlaceKind.COORDINATES, null, dimension, n[0], n[1], n[2], n[3]));
    }

    private static boolean isId(String s) {
        return s.matches("[a-z0-9_.-]+:[a-z0-9_./-]+");
    }
}
