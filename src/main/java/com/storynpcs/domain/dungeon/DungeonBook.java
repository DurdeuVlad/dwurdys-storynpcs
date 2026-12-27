package com.storynpcs.domain.dungeon;

import com.storynpcs.domain.board.BoardReset;
import com.storynpcs.domain.progression.PlayerProgression;

/**
 * The rules about chests, records and difficulties, on what one player has done in one dungeon.
 * Nothing here saves; whoever calls it holds the lock of the player.
 */
public final class DungeonBook {

    /** What {@link #chestsLeft} says when there is no limit. */
    public static final int NO_LIMIT = -1;

    private final PlayerProgression player;
    private final Dungeon dungeon;
    private final DungeonRecord record;
    private final BoardReset.Period now;

    /** @param now the day or week that is on, see {@link Dungeon#getReset} */
    public DungeonBook(PlayerProgression player, Dungeon dungeon, BoardReset.Period now) {
        this.player = player;
        this.dungeon = dungeon;
        this.now = now;
        DungeonRecord had = player.getDungeons().get(dungeon.getId());
        this.record = had == null ? new DungeonRecord() : had;
    }

    /** Only somebody who has done something gets a record. */
    private void keep() { player.getDungeons().put(dungeon.getId(), record); }

    private int opened() { return record.getSince() == now.start().getEpochSecond() ? record.getChests() : 0; }

    /** How many chests the player can still open today or this week, or {@link #NO_LIMIT}. */
    public int chestsLeft() {
        return dungeon.getChests() == 0 ? NO_LIMIT : Math.max(0, dungeon.getChests() - opened());
    }

    /** @return false when the player had no chest left */
    public boolean takeChest() {
        if (chestsLeft() == 0) return false;
        record.setChests(opened() + 1);
        record.setSince(now.start().getEpochSecond());
        keep();
        return true;
    }

    /** The bonus of the random dungeon comes once a day or week, whichever dungeon it was. */
    public boolean takeRandomBonus(BoardReset.Period today) {
        long start = today.start().getEpochSecond();
        if (player.getLastRandomDungeon() >= start) return false;
        player.setLastRandomDungeon(start);
        return true;
    }

    /** @return whether that was faster than ever before; also the first time */
    public boolean finish(String difficulty, int seconds) {
        record.getFinished().merge(difficulty, 1, Integer::sum);
        Integer before = record.getBest().get(difficulty);
        boolean isBest = before == null || seconds < before;
        if (isBest) record.getBest().put(difficulty, seconds);
        keep();
        return isBest;
    }

    public int times() { return record.times(); }

    public int times(String difficulty) { return record.getFinished().getOrDefault(difficulty, 0); }

    /** In seconds; 0 when it was never finished. */
    public int best(String difficulty) { return record.getBest().getOrDefault(difficulty, 0); }

    /** Whether the player has done what comes before a difficulty, counted from 0. */
    public boolean isOpen(int difficulty) {
        return difficulty <= 0 || !dungeon.getDifficulties().get(difficulty).isAfterPrevious()
                || times(dungeon.getDifficulties().get(difficulty - 1).getKey()) > 0;
    }

    /** How often a player finished a dungeon at this difficulty or a harder one; a blank key stands for any. */
    public static int timesFrom(PlayerProgression player, com.storynpcs.domain.common.NamespacedId id,
                                Dungeon dungeon, String key) {
        DungeonRecord record = player.getDungeons().get(id);
        if (record == null) return 0;
        int from = dungeon == null || key.isBlank() ? -1 : dungeon.numberOf(key);
        if (key.isBlank()) return record.times();
        if (from < 0) return record.getFinished().getOrDefault(key, 0);
        return dungeon.getDifficulties().stream().skip(from)
                .mapToInt(one -> record.getFinished().getOrDefault(one.getKey(), 0)).sum();
    }

    /** All dungeons that a player ever finished, each run counted. */
    public static int timesInAll(PlayerProgression player) {
        return player.getDungeons().values().stream().mapToInt(DungeonRecord::times).sum();
    }
}
