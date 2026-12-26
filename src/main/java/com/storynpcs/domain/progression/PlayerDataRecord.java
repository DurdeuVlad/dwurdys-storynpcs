package com.storynpcs.domain.progression;

import com.storynpcs.domain.common.NamespacedId;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * What an operator can look at and correct about one player: quests, standing,
 * travel places and conversations. Edited as a copy; {@link #changesTo} says
 * what to change, so whatever the player did in the meantime stays.
 *
 * @param quests    state of every quest the player has touched
 * @param factions  points with every faction where they differ from the start
 * @param places    travel places the player has found
 * @param dialogues conversations the player has had
 * @param mail      letters in the mailbox, only to look at
 */
public record PlayerDataRecord(Map<NamespacedId, QuestProgressState.Status> quests,
                               Map<NamespacedId, Integer> factions,
                               Set<NamespacedId> places,
                               Set<NamespacedId> dialogues,
                               int mail) {

    public enum Kind { QUEST, FACTION, PLACE, DIALOGUE }

    /**
     * One correction. The value is a {@link QuestProgressState.Status}, points,
     * or "true"; empty takes the entry away, as if it never happened.
     */
    public record Change(Kind kind, NamespacedId id, String value) {
        public Change {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(id, "id");
            value = value == null ? "" : value;
        }
    }

    public PlayerDataRecord {
        quests = new TreeMap<>(quests == null ? Map.of() : quests);
        factions = new TreeMap<>(factions == null ? Map.of() : factions);
        places = new TreeSet<>(places == null ? Set.of() : places);
        dialogues = new TreeSet<>(dialogues == null ? Set.of() : dialogues);
    }

    public PlayerDataRecord copy() { return new PlayerDataRecord(quests, factions, places, dialogues, mail); }

    /** What has to change to get from this record to the edited one. */
    public List<Change> changesTo(PlayerDataRecord edited) {
        List<Change> changes = new ArrayList<>();
        compare(Kind.QUEST, quests, edited.quests, changes);
        compare(Kind.FACTION, factions, edited.factions, changes);
        compare(Kind.PLACE, asMap(places), asMap(edited.places), changes);
        compare(Kind.DIALOGUE, asMap(dialogues), asMap(edited.dialogues), changes);
        return changes;
    }

    private static Map<NamespacedId, Boolean> asMap(Set<NamespacedId> ids) {
        Map<NamespacedId, Boolean> map = new TreeMap<>();
        for (NamespacedId id : ids) map.put(id, true);
        return map;
    }

    private static <V> void compare(Kind kind, Map<NamespacedId, V> before, Map<NamespacedId, V> after,
                                    List<Change> changes) {
        for (var entry : after.entrySet()) {
            if (!entry.getValue().equals(before.get(entry.getKey()))) {
                changes.add(new Change(kind, entry.getKey(), entry.getValue().toString()));
            }
        }
        for (NamespacedId id : before.keySet()) {
            if (!after.containsKey(id)) changes.add(new Change(kind, id, ""));
        }
    }
}
