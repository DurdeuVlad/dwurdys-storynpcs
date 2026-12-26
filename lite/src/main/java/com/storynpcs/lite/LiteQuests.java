package com.storynpcs.lite;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.faction.Faction;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.quest.QuestTargets;
import com.storynpcs.domain.quest.RepeatSchedule;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.yaml.DefinitionRegistry;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The quest rules of the mod, without Minecraft: the same quest files, the same player files and
 * the same order of events. Used from the server thread only.
 */
public final class LiteQuests {
    private static final RepeatSchedule REPEAT = RepeatSchedule.utcDefault();

    private final DefinitionRegistry registry;
    private final ProgressionRepository players;
    private final Clock clock;
    private final Logger log;

    public LiteQuests(DefinitionRegistry registry, ProgressionRepository players, Clock clock, Logger log) {
        this.registry = registry;
        this.players = players;
        this.clock = clock;
        this.log = log;
    }

    public PlayerProgression progress(QuestPlayer player) {
        return players.getOrCreate(player.id());
    }

    /** One quest in progress. */
    public record Active(Quest quest, QuestProgressState state) {
        public int count(QuestObjective o) {
            return Math.min(state.getCount(o.getId()), o.getRequiredCount());
        }

        public boolean done(QuestObjective o) {
            return state.getCount(o.getId()) >= o.getRequiredCount();
        }

        boolean allDone() {
            return objectives(quest).stream().allMatch(this::done);
        }
    }

    public List<Active> active(QuestPlayer player) {
        List<Active> out = new ArrayList<>();
        progress(player).getQuests().forEach((id, state) -> {
            if (state != null && state.getStatus() == QuestProgressState.Status.IN_PROGRESS) {
                registry.getQuest(id).ifPresent(quest -> out.add(new Active(quest, state)));
            }
        });
        return out;
    }

    public boolean canStart(QuestPlayer player, NamespacedId questId) {
        Quest quest = registry.getQuest(questId).orElse(null);
        if (quest == null) return false;
        var quests = progress(player).getQuests();
        QuestProgressState state = quests.get(questId);
        if (state != null && state.getStatus() == QuestProgressState.Status.IN_PROGRESS) return false;
        if (state != null && state.getStatus() == QuestProgressState.Status.COMPLETED
                && !REPEAT.canRepeat(quest.getRepeatType(),
                        Instant.ofEpochMilli(state.getLastCompletedAtEpochMillis()), clock.instant())) return false;
        return quest.getPrerequisites() == null || quest.getPrerequisites().stream().allMatch(id -> {
            QuestProgressState required = quests.get(id);
            return required != null && required.getStatus() == QuestProgressState.Status.COMPLETED;
        });
    }

    public boolean start(QuestPlayer player, NamespacedId questId) {
        if (!canStart(player, questId)) return false;
        Quest quest = registry.getQuest(questId).orElseThrow();
        change(player, progression -> {
            QuestProgressState state = progression.getQuestState(questId);
            if (state.getStatus() == QuestProgressState.Status.COMPLETED) state.getObjectiveCounts().clear();
            state.setStatus(QuestProgressState.Status.IN_PROGRESS);
            state.advanceStateRevision();
        });
        player.questStarted(quest);
        if (quest.getRepeatType().autoCompletes()) finishIfDone(player, questId);
        return true;
    }

    public boolean advance(QuestPlayer player, NamespacedId questId, String objectiveId, int amount) {
        if (amount <= 0) return false;
        Active active = running(player, questId);
        if (active == null) return false;
        QuestObjective objective = objectives(active.quest()).stream()
                .filter(o -> Objects.equals(o.getId(), objectiveId)).findFirst().orElse(null);
        if (objective == null || active.done(objective)) return false;
        change(player, progression -> {
            QuestProgressState state = progression.getQuestState(questId);
            state.incrementCount(objectiveId, amount);
            state.advanceStateRevision();
        });
        player.questProgress(active.quest(), objective, running(player, questId).count(objective));
        finishIfDone(player, questId);
        return true;
    }

    public void killed(QuestPlayer player, String entityType, Predicate<String> hasTag, String npcId, String factionId) {
        for (Active active : active(player)) {
            for (QuestObjective o : objectives(active.quest())) {
                if (o.getType() == QuestObjective.Type.KILL_ENTITY && !active.done(o)
                        && QuestTargets.matchesKill(o.getTarget(), entityType, hasTag, npcId, factionId)) {
                    advance(player, active.quest().getId(), o.getId(), 1);
                }
            }
        }
    }

    /**
     * A conversation starts: hand over requested items and credit the talk. A talk objective counts
     * once everything listed before it is done, so "kill three, then report back" cannot be
     * reported back early.
     */
    public void talkedTo(QuestPlayer player, String npcId) {
        for (Active active : active(player)) {
            List<QuestObjective> toHandOver = new ArrayList<>();
            for (QuestObjective o : objectives(active.quest())) {
                if (active.done(o)) continue;
                if (o.getType() == QuestObjective.Type.TALK_TO_NPC && o.getTarget() != null
                        && npcId.equals(o.getTarget().trim())) {
                    boolean delivered = true;
                    for (QuestObjective items : toHandOver) delivered &= handOver(player, active, items);
                    if (delivered) advance(player, active.quest().getId(), o.getId(), 1);
                    break;
                }
                if (!isHandOver(o) || player.held(o) < o.getRequiredCount()) break;
                toHandOver.add(o);
            }
        }
    }

    /** Once a second per player: what they carry and where they stand. */
    public void scan(QuestPlayer player) {
        for (Active active : active(player)) {
            List<QuestObjective> objectives = objectives(active.quest());
            for (int i = 0; i < objectives.size(); i++) {
                QuestObjective o = objectives.get(i);
                if (active.done(o)) continue;
                if (o.getType() == QuestObjective.Type.COLLECT_ITEM) {
                    int held = player.held(o);
                    if (!o.isConsume()) {
                        // The most carried at once counts, so a player may store or use the items afterwards.
                        advance(player, active.quest().getId(), o.getId(),
                                Math.min(held, o.getRequiredCount()) - active.count(o));
                    } else if (held >= o.getRequiredCount() && objectives.stream().skip(i + 1L)
                            .noneMatch(later -> later.getType() == QuestObjective.Type.TALK_TO_NPC)) {
                        handOver(player, active, o);
                    }
                } else if (o.getType() == QuestObjective.Type.VISIT_LOCATION && player.isAt(o.getTarget())) {
                    advance(player, active.quest().getId(), o.getId(), o.getRequiredCount() - active.count(o));
                }
            }
        }
    }

    /** Finishes quests whose rewards were interrupted by a crash. */
    public void resume(QuestPlayer player) {
        for (Active active : active(player)) {
            if (!objectives(active.quest()).isEmpty()) finishIfDone(player, active.quest().getId());
        }
    }

    /** What the tracker shows: items to hand over count as soon as they are carried. */
    public int visibleCount(QuestPlayer player, Active active, QuestObjective o) {
        return active.done(o) || !isHandOver(o) ? active.count(o)
                : Math.min(player.held(o), o.getRequiredCount());
    }

    public void adjustFaction(QuestPlayer player, NamespacedId factionId, int delta) {
        Faction faction = registry.getFaction(factionId).orElse(null);
        if (faction == null) {
            log.warning("Unknown faction: " + factionId);
            return;
        }
        change(player, progression -> addPoints(progression, faction, delta));
    }

    /** Forces the quest to its end, as the COMPLETE_QUEST action does. */
    public void complete(QuestPlayer player, NamespacedId questId) {
        Quest quest = registry.getQuest(questId).orElse(null);
        if (quest == null || progress(player).peekQuestState(questId).getStatus()
                == QuestProgressState.Status.COMPLETED) return;

        List<QuestReward> rewards = quest.getRewards() == null ? List.of() : quest.getRewards();
        int index = 0;
        for (QuestReward reward : rewards) {
            String key = index++ + "|" + reward.getType() + "|" + reward.getTarget() + "|" + reward.getAmount();
            if (reward.getType() == QuestReward.Type.FACTION_POINTS) continue;
            Set<String> given = progress(player).getDeliveredQuestRewards().get(questId);
            if (given != null && given.contains(key)) continue;
            // Written down first: a crash may lose this reward but never gives it twice.
            change(player, progression -> progression.getDeliveredQuestRewards()
                    .computeIfAbsent(questId, k -> new HashSet<>()).add(key));
            try {
                switch (reward.getType()) {
                    case ITEM -> player.giveItem(reward.getTarget(), reward.getAmount());
                    case EXPERIENCE -> player.giveExperience(reward.getAmount());
                    case COMMAND -> player.runCommand(reward.getTarget());
                    default -> { }
                }
            } catch (RuntimeException e) {
                log.log(Level.WARNING, "Quest " + questId + " could not give its reward " + key, e);
            }
        }
        change(player, progression -> {
            for (QuestReward reward : rewards) {
                if (reward.getType() != QuestReward.Type.FACTION_POINTS) continue;
                registry.getFaction(NamespacedId.of(reward.getTarget()))
                        .ifPresent(faction -> addPoints(progression, faction, reward.getAmount()));
            }
            QuestProgressState state = progression.getQuestState(questId);
            state.setStatus(QuestProgressState.Status.COMPLETED);
            state.setLastCompletedAtEpochMillis(clock.millis());
            state.advanceStateRevision();
            progression.getDeliveredQuestRewards().remove(questId);
        });
        player.questCompleted(quest);
    }

    private void finishIfDone(QuestPlayer player, NamespacedId questId) {
        Active active = running(player, questId);
        if (active != null && active.allDone()) complete(player, questId);
    }

    private Active running(QuestPlayer player, NamespacedId questId) {
        return active(player).stream().filter(a -> a.quest().getId().equals(questId)).findFirst().orElse(null);
    }

    private boolean handOver(QuestPlayer player, Active active, QuestObjective o) {
        int missing = o.getRequiredCount() - active.count(o);
        return player.take(o, missing) && advance(player, active.quest().getId(), o.getId(), missing);
    }

    private static boolean isHandOver(QuestObjective o) {
        return o.getType() == QuestObjective.Type.COLLECT_ITEM && o.isConsume();
    }

    private static void addPoints(PlayerProgression progression, Faction faction, int delta) {
        progression.adjustFactionScore(faction.getId(), delta, faction.getDefaultPoints());
        progression.setFactionRevision(Math.addExact(progression.getFactionRevision(), 1L));
    }

    static List<QuestObjective> objectives(Quest quest) {
        return quest.getObjectives() == null ? List.of() : quest.getObjectives();
    }

    /** Applies a change and saves it. When it can't be saved, memory goes back to what the file says. */
    void change(QuestPlayer player, Consumer<PlayerProgression> change) {
        PlayerProgression progression = progress(player);
        PlayerProgression before = progression.copy();
        try {
            change.accept(progression);
            progression.setQuestRevision(Math.addExact(progression.getQuestRevision(), 1L));
            players.save(player.id(), progression);
        } catch (IOException | RuntimeException e) {
            progression.restoreFrom(before);
            throw e instanceof IOException io ? new UncheckedIOException(io) : (RuntimeException) e;
        }
    }
}
