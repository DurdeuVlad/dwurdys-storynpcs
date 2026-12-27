package com.storynpcs.domain.dungeon;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.progression.PlayerProgression;

import java.util.Optional;

/**
 * Which dungeon a quest or a condition means: {@code mymod:crypt} at any difficulty,
 * {@code mymod:crypt#hard} at that one or a harder one, or {@code *} for any dungeon.
 *
 * @param dungeon    null for any
 * @param difficulty blank for any
 */
public record DungeonAim(NamespacedId dungeon, String difficulty) {

    public static final String ANY = "*";

    /** Empty when it cannot be read. */
    public static Optional<DungeonAim> parse(String written) {
        String text = written == null ? "" : written.trim();
        if (text.equals(ANY)) return Optional.of(new DungeonAim(null, ""));
        int at = text.indexOf('#');
        String key = at < 0 ? "" : text.substring(at + 1).trim();
        if (at >= 0 && !key.matches(DungeonDifficulty.KEY)) return Optional.empty();
        return NamespacedId.parse(at < 0 ? text : text.substring(0, at).trim()).map(id -> new DungeonAim(id, key));
    }

    /** @param dungeon as it is now, to know which difficulties are harder; null when it is gone */
    public boolean means(NamespacedId finished, Dungeon dungeon, String key) {
        if (this.dungeon == null) return true;
        if (!this.dungeon.equals(finished)) return false;
        if (difficulty.isBlank() || difficulty.equals(key)) return true;
        int from = dungeon == null ? -1 : dungeon.numberOf(difficulty);
        return from >= 0 && dungeon.numberOf(key) >= from;
    }

    /** How often a player has done it. */
    public int times(PlayerProgression player, Dungeon dungeon) {
        return this.dungeon == null ? DungeonBook.timesInAll(player)
                : DungeonBook.timesFrom(player, this.dungeon, dungeon, difficulty);
    }

    @Override
    public String toString() {
        return dungeon == null ? ANY : difficulty.isBlank() ? dungeon.toString() : dungeon + "#" + difficulty;
    }
}
