package com.storynpcs.domain.ranking;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dungeon.DungeonBook;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.domain.progression.QuestProgressState;

import java.util.HashMap;
import java.util.Map;

/** The few numbers of a player that boards need, so that nobody's whole record has to stay in memory. */
public record RankedPlayer(String name, boolean hidden, int quests, int titles, int dungeons, int regions, int level, long coins,
                           Map<NamespacedId, Integer> defeats, Map<NamespacedId, Integer> drops,
                           Map<NamespacedId, Integer> factions) {

    /** @param level what the level is now; it is not always part of the record */
    public static RankedPlayer of(PlayerProgression progress, int level) {
        synchronized (progress) {
            int quests = (int) progress.getQuests().values().stream().filter(state -> state != null
                    && (state.getStatus() == QuestProgressState.Status.COMPLETED
                    || state.getLastCompletedAtEpochMillis() > 0)).count() + progress.getPastBoardTasks();
            Map<NamespacedId, Integer> defeats = new HashMap<>();
            Map<NamespacedId, Integer> drops = new HashMap<>();
            for (NamespacedId npc : progress.beatenNpcs()) {
                defeats.put(npc, progress.getNpcDefeats(npc));
                drops.put(npc, progress.getBossDrops(npc).size());
            }
            return new RankedPlayer(progress.getLastName(), progress.isHiddenFromRankings(), quests,
                    progress.getEarnedTitles().size(), DungeonBook.timesInAll(progress),
                    progress.getFoundRegions().size(), level,
                    progress.getLastCoins() + progress.getWaitingCoins(),
                    Map.copyOf(defeats), Map.copyOf(drops), new HashMap<>(progress.getFactionPoints()));
        }
    }

    /** @param target blank for all NPCs */
    public long value(RankingBy by, String target) {
        return switch (by) {
            case QUESTS -> quests;
            case TITLES -> titles;
            case DUNGEONS -> dungeons;
            case REGIONS -> regions;
            case LEVEL -> level;
            case COINS -> coins;
            case NPC_DEFEATS -> amount(defeats, target);
            case BOSS_DROPS -> amount(drops, target);
            case FACTION -> target.isBlank() ? 0 : amount(factions, target);
            case SCORE -> 0; // the scoreboard knows it, not the record
        };
    }

    private static long amount(Map<NamespacedId, Integer> amounts, String target) {
        if (target.isBlank()) return amounts.values().stream().mapToLong(Integer::longValue).sum();
        return NamespacedId.parse(target).map(id -> amounts.getOrDefault(id, 0)).orElse(0);
    }
}
