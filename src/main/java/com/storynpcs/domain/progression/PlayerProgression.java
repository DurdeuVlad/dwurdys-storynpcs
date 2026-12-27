package com.storynpcs.domain.progression;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.board.BoardRecord;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dungeon.DungeonRecord;

import java.util.*;

/**
 * Separate, crash-safe player progression state.
 * Stores quest progress, faction standing, and dialogue interaction history.
 */
public class PlayerProgression {
    @JsonProperty(required = true)
    private UUID playerUuid;

    @JsonProperty
    private Map<NamespacedId, QuestProgressState> quests = new HashMap<>();

    @JsonProperty
    private Map<NamespacedId, Integer> factionPoints = new HashMap<>();

    @JsonProperty
    private Set<String> visitedDialogueNodes = new HashSet<>();

    @JsonProperty
    private long questRevision;

    /** Optimistic-concurrency clock for faction-standing mutations. */
    @JsonProperty
    private long factionRevision;

    @JsonProperty
    private Map<NamespacedId, PendingQuestCompletion> pendingQuestCompletions = new HashMap<>();

    /**
     * Durable idempotency marks for non-atomic quest reward side effects
     * (XP or item grants). A reward is marked before it is delivered and the
     * marks are cleared when the completion commits, so a retry after a
     * failed commit cannot grant the same reward twice.
     */
    @JsonProperty
    private Map<NamespacedId, Set<String>> deliveredQuestRewards = new HashMap<>();

    /** Durable mailbox (issue #71 — postman/mailbox role). Newest-last insertion order. */
    @JsonProperty
    private List<MailMessage> mailbox = new ArrayList<>();

    /** Unlocked transport destinations (issue #72 — transport locations). */
    @JsonProperty
    private Set<NamespacedId> unlockedTransportLocations = new HashSet<>();

    /**
     * Durable idempotency ledger for request-id-keyed mutations whose effect
     * commits in the same save as this record (issue #57 — P2-3). Value is
     * {@code fingerprint\n<outcome payload>} — the fingerprint blocks a reused
     * request id bound to different input, and the payload lets a replay after
     * restart return the recorded outcome instead of re-executing (which would
     * double-apply non-idempotent mutations like faction ADJUST). Bounded FIFO
     * so the ledger cannot grow without limit.
     */
    @JsonProperty
    private LinkedHashMap<String, String> appliedActionRequests = new LinkedHashMap<>();

    private static final int MAX_APPLIED_ACTION_REQUESTS = 512;

    /**
     * Durable companion-wage backstop (issue #57 — P2-3): companion entity UUID
     * string -> last charged wage period. The entity-owned {@code WageLedger}
     * only persists on periodic entity NBT saves, so a crash between the
     * emerald deduction and that save loses the period marker and the next
     * period boundary would double-charge. This map is force-saved on each
     * successful charge, narrowing the uncovered window to the deduction-to-
     * save gap itself. Bounded FIFO — dismissed companions' entries evict.
     */
    @JsonProperty
    private LinkedHashMap<String, Long> companionWagePeriods = new LinkedHashMap<>();

    private static final int MAX_COMPANION_WAGE_PERIODS = 256;

    /** NPC definition -> Minecraft day of the last gift, for gifts that come once or daily. */
    @JsonProperty
    private Map<NamespacedId, Long> giftDays = new HashMap<>();

    /** Lessons of trainers this player had, by NPC and lesson id. */
    @JsonProperty
    private Map<NamespacedId, Map<String, LessonRecord>> lessons = new HashMap<>();

    /**
     * Optional shared-party membership (P5-5): the durable
     * {@link com.storynpcs.domain.quest.TeamProgressionStore} holds the team
     * record; this field is the per-player lookup so membership survives
     * reconnect without scanning every team.
     */
    @JsonProperty
    private UUID teamId;


    /** Regions this player has been to. */
    @JsonProperty
    private Set<NamespacedId> foundRegions = new HashSet<>();

    /** Rewards that wait for this player to pick one, the oldest first. */
    @JsonProperty
    private List<RewardChoice> rewardChoices = new ArrayList<>();

    /** More than this only gather when somebody never picks; then the oldest goes. */
    public static final int MAX_REWARD_CHOICES = 100;

    /** All experience this player ever earned, or {@link #EARNED_UNKNOWN} before it was first counted. */
    @JsonProperty
    private long earnedExperience = EARNED_UNKNOWN;

    public static final long EARNED_UNKNOWN = -1;

    /** Titles this player has earned, also those that no file describes any more. */
    @JsonProperty
    private Set<NamespacedId> earnedTitles = new java.util.LinkedHashSet<>();

    /** The title above the name; null for none. */
    @JsonProperty
    private NamespacedId wornTitle;

    /** What this player has from each quest board. */
    @JsonProperty
    private Map<NamespacedId, BoardRecord> boards = new HashMap<>();

    /** What this player has done in each dungeon. */
    @JsonProperty
    private Map<NamespacedId, DungeonRecord> dungeons = new HashMap<>();

    /** The day or week in which this player last got the bonus of a random dungeon, in seconds since 1970. */
    @JsonProperty
    private long lastRandomDungeon;

    /** How often this player beat each NPC, alone or with others. */
    @JsonProperty
    private Map<NamespacedId, Integer> npcDefeats = new HashMap<>();

    /** Boss -> item with its data -> how many of them this player picked up. */
    @JsonProperty
    private Map<NamespacedId, Map<String, Integer>> bossDrops = new HashMap<>();

    /** The name this player had when they were last here, for boards that also show who is away. Blank before that. */
    @JsonProperty
    private String lastName = "";

    /** The level this player had then; 0 before that. */
    @JsonProperty
    private int lastLevel;

    /** Finished tasks of quest boards that made room for new ones; they still count as quests done. */
    @JsonProperty
    private int pastBoardTasks;

    /** Whether no ranking shows this player. */
    @JsonProperty
    private boolean hiddenFromRankings;

    /** How skill checks of answers went, by {@code dialogueId#nodeId#checkId}; the oldest first. */
    @JsonProperty
    private LinkedHashMap<String, com.storynpcs.domain.check.CheckRecord> checks = new LinkedHashMap<>();

    /** More than any world has; then the oldest is forgotten. */
    public static final int MAX_CHECKS = 2000;

    /** The coins this player had when last seen, for rankings; the real ones are saved with the player. */
    @JsonProperty
    private int lastCoins;

    /** Coins earned while away, which go into the wallet at the next visit. */
    @JsonProperty
    private long waitingCoins;

    /** Looks of sites that this player was given, whatever they did. */
    @JsonProperty
    private Map<NamespacedId, String> givenLooks = new HashMap<>();

    public PlayerProgression() {}

    public PlayerProgression(UUID playerUuid) {
        this.playerUuid = Objects.requireNonNull(playerUuid, "playerUuid");
    }

    public UUID getPlayerUuid() { return playerUuid; }
    public void setPlayerUuid(UUID playerUuid) { this.playerUuid = playerUuid; }

    public Map<NamespacedId, QuestProgressState> getQuests() { return quests; }
    public void setQuests(Map<NamespacedId, QuestProgressState> quests) { this.quests = quests; }

    public Map<NamespacedId, Integer> getFactionPoints() { return factionPoints; }
    public void setFactionPoints(Map<NamespacedId, Integer> factionPoints) { this.factionPoints = factionPoints; }

    public Set<String> getVisitedDialogueNodes() { return visitedDialogueNodes; }
    public void setVisitedDialogueNodes(Set<String> visitedDialogueNodes) { this.visitedDialogueNodes = visitedDialogueNodes; }

    public long getQuestRevision() { return questRevision; }

    /** The Minecraft day of the last gift from this NPC; empty when there was none. */
    public java.util.Optional<Long> giftDay(NamespacedId npcId) {
        return java.util.Optional.ofNullable(giftDays.get(npcId));
    }
    public void setGiftDay(NamespacedId npcId, long day) { giftDays.put(npcId, day); }
    public Map<NamespacedId, Long> getGiftDays() { return giftDays; }
    public void setGiftDays(Map<NamespacedId, Long> giftDays) {
        this.giftDays = giftDays == null ? new HashMap<>() : new HashMap<>(giftDays);
    }

    public Map<NamespacedId, Map<String, LessonRecord>> getLessons() { return lessons; }
    public void setLessons(Map<NamespacedId, Map<String, LessonRecord>> lessons) {
        this.lessons = lessons == null ? new HashMap<>() : copyOf(lessons);
    }

    private static Map<NamespacedId, Map<String, LessonRecord>> copyOf(
            Map<NamespacedId, Map<String, LessonRecord>> lessons) {
        Map<NamespacedId, Map<String, LessonRecord>> copy = new HashMap<>();
        lessons.forEach((npc, had) -> copy.put(npc, new HashMap<>(had)));
        return copy;
    }

    public Set<NamespacedId> getFoundRegions() { return foundRegions; }
    public void setFoundRegions(Set<NamespacedId> found) {
        this.foundRegions = found == null ? new HashSet<>() : new HashSet<>(found);
    }

    public List<RewardChoice> getRewardChoices() { return rewardChoices; }
    public void setRewardChoices(List<RewardChoice> choices) {
        this.rewardChoices = choices == null ? new ArrayList<>() : new ArrayList<>(choices);
    }
    public void addRewardChoice(RewardChoice choice) {
        rewardChoices.add(choice);
        while (rewardChoices.size() > MAX_REWARD_CHOICES) rewardChoices.removeFirst();
    }

    public long getEarnedExperience() { return earnedExperience; }
    public void setEarnedExperience(long earned) { this.earnedExperience = Math.max(EARNED_UNKNOWN, earned); }

    public Set<NamespacedId> getEarnedTitles() { return earnedTitles; }
    public void setEarnedTitles(Set<NamespacedId> earned) {
        this.earnedTitles = earned == null ? new java.util.LinkedHashSet<>() : new java.util.LinkedHashSet<>(earned);
    }

    public synchronized int getNpcDefeats(NamespacedId npcId) { return npcDefeats.getOrDefault(npcId, 0); }

    public synchronized void setNpcDefeats(NamespacedId npcId, int times) {
        if (times > 0) npcDefeats.put(npcId, times);
        else npcDefeats.remove(npcId);
    }

    /** Every NPC that this player beat or that left them something. */
    public synchronized Set<NamespacedId> beatenNpcs() {
        Set<NamespacedId> all = new HashSet<>(npcDefeats.keySet());
        all.addAll(bossDrops.keySet());
        return all;
    }

    public synchronized Map<String, Integer> getBossDrops(NamespacedId npcId) {
        return Map.copyOf(bossDrops.getOrDefault(npcId, Map.of()));
    }

    /** @return whether it is the first of its kind */
    public synchronized boolean addBossDrop(NamespacedId npcId, String item, int amount) {
        return bossDrops.computeIfAbsent(npcId, id -> new LinkedHashMap<>()).merge(item, amount, Integer::sum) == amount;
    }

    public synchronized void clearBossDrops(NamespacedId npcId) { bossDrops.remove(npcId); }

    private static Map<NamespacedId, Map<String, Integer>> copyOfDrops(Map<NamespacedId, Map<String, Integer>> drops) {
        Map<NamespacedId, Map<String, Integer>> copy = new HashMap<>();
        drops.forEach((id, items) -> copy.put(id, new LinkedHashMap<>(items)));
        return copy;
    }

    public String getLastName() { return lastName; }
    public void setLastName(String lastName) { this.lastName = lastName == null ? "" : lastName; }

    public int getPastBoardTasks() { return pastBoardTasks; }
    public void setPastBoardTasks(int count) { this.pastBoardTasks = Math.max(0, count); }

    public int getLastLevel() { return lastLevel; }
    public void setLastLevel(int lastLevel) { this.lastLevel = Math.max(0, lastLevel); }

    public int getLastCoins() { return lastCoins; }
    public void setLastCoins(int coins) { this.lastCoins = Math.max(0, coins); }

    public long getWaitingCoins() { return waitingCoins; }
    public void setWaitingCoins(long coins) { this.waitingCoins = Math.max(0, coins); }

    public boolean isHiddenFromRankings() { return hiddenFromRankings; }
    public void setHiddenFromRankings(boolean hidden) { this.hiddenFromRankings = hidden; }

    public NamespacedId getWornTitle() { return wornTitle; }
    public void setWornTitle(NamespacedId wornTitle) { this.wornTitle = wornTitle; }

    public Map<NamespacedId, BoardRecord> getBoards() { return boards; }
    public void setBoards(Map<NamespacedId, BoardRecord> boards) {
        this.boards = boards == null ? new HashMap<>() : new HashMap<>(boards);
    }
    private static Map<NamespacedId, BoardRecord> copyOfBoards(Map<NamespacedId, BoardRecord> boards) {
        Map<NamespacedId, BoardRecord> copy = new HashMap<>();
        boards.forEach((id, record) -> copy.put(id, record.copy()));
        return copy;
    }

    public Map<NamespacedId, DungeonRecord> getDungeons() { return dungeons; }
    public void setDungeons(Map<NamespacedId, DungeonRecord> dungeons) {
        this.dungeons = dungeons == null ? new HashMap<>() : new HashMap<>(dungeons);
    }
    private static Map<NamespacedId, DungeonRecord> copyOfDungeons(Map<NamespacedId, DungeonRecord> dungeons) {
        Map<NamespacedId, DungeonRecord> copy = new HashMap<>();
        dungeons.forEach((id, record) -> copy.put(id, record.copy()));
        return copy;
    }

    public Map<NamespacedId, String> getGivenLooks() { return givenLooks; }
    public void setGivenLooks(Map<NamespacedId, String> looks) {
        this.givenLooks = looks == null ? new HashMap<>() : new HashMap<>(looks);
    }

    public long getLastRandomDungeon() { return lastRandomDungeon; }
    public void setLastRandomDungeon(long start) { this.lastRandomDungeon = start; }

    /** Shared-party membership; {@code null} means the player is in no team. */
    public UUID getTeamId() { return teamId; }
    public void setTeamId(UUID teamId) { this.teamId = teamId; }
    public void setQuestRevision(long revision) {
        if (revision < 0) throw new IllegalArgumentException("revision must be non-negative");
        this.questRevision = revision;
    }

    public long getFactionRevision() { return factionRevision; }
    public void setFactionRevision(long revision) {
        if (revision < 0) throw new IllegalArgumentException("revision must be non-negative");
        this.factionRevision = revision;
    }

    public Map<NamespacedId, PendingQuestCompletion> getPendingQuestCompletions() {
        return pendingQuestCompletions;
    }

    public void setPendingQuestCompletions(Map<NamespacedId, PendingQuestCompletion> pending) {
        pendingQuestCompletions = pending == null ? new HashMap<>() : new HashMap<>(pending);
        for (Map.Entry<NamespacedId, PendingQuestCompletion> entry : pendingQuestCompletions.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null
                    || !entry.getKey().equals(entry.getValue().questId())) {
                throw new IllegalArgumentException("pending quest completion key does not match its quest ID");
            }
        }
    }

    /** Durable per-quest reward-delivery marks used for idempotent retry after a failed commit. */
    public Map<NamespacedId, Set<String>> getDeliveredQuestRewards() {
        return deliveredQuestRewards;
    }

    public void setDeliveredQuestRewards(Map<NamespacedId, Set<String>> delivered) {
        deliveredQuestRewards = new HashMap<>();
        if (delivered == null) return;
        for (Map.Entry<NamespacedId, Set<String>> entry : delivered.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                throw new IllegalArgumentException("delivered quest rewards require non-null keys and values");
            }
            deliveredQuestRewards.put(entry.getKey(), new HashSet<>(entry.getValue()));
        }
    }

    /** Unlocked transport destination IDs. */
    public Set<NamespacedId> getUnlockedTransportLocations() { return unlockedTransportLocations; }
    public void setUnlockedTransportLocations(Set<NamespacedId> unlocked) {
        this.unlockedTransportLocations = unlocked == null ? new HashSet<>() : new HashSet<>(unlocked);
    }

    /**
     * Durable request ledger — raw map for serde only; mutate via
     * {@link #recordAppliedActionRequest}.
     */
    public Map<String, String> getAppliedActionRequests() { return appliedActionRequests; }
    public void setAppliedActionRequests(Map<String, String> applied) {
        this.appliedActionRequests = new LinkedHashMap<>();
        if (applied == null) return;
        applied.forEach((id, value) -> {
            if (id == null || id.isBlank() || value == null) {
                throw new IllegalArgumentException("applied action requests require non-blank ids and non-null values");
            }
            this.appliedActionRequests.put(id, value);
        });
        while (this.appliedActionRequests.size() > MAX_APPLIED_ACTION_REQUESTS) {
            this.appliedActionRequests.remove(this.appliedActionRequests.keySet().iterator().next());
        }
    }

    /** Recorded outcome for a request id, or {@code null} when this request never committed. */
    public String appliedActionOutcome(UUID requestId) {
        return requestId == null ? null : appliedActionRequests.get(requestId.toString());
    }

    /**
     * Records a committed request outcome. Must be called inside the same
     * mutation critical section so the marker and the effect land in one
     * durable save — that atomicity is what makes replay dedup crash-safe.
     * The ledger is bounded ({@link #MAX_APPLIED_ACTION_REQUESTS}, FIFO);
     * after a marker is evicted the dedup guarantee degrades to the
     * operation's natural idempotency — faction replays are bounded by
     * monotonically increasing revisions and transport unlocks are
     * idempotent set additions, so eviction cannot double-apply effects.
     */
    public void recordAppliedActionRequest(UUID requestId, String fingerprint, String outcome) {
        if (requestId == null) throw new IllegalArgumentException("requestId cannot be null");
        if (fingerprint == null || fingerprint.isBlank()) {
            throw new IllegalArgumentException("fingerprint cannot be blank");
        }
        if (outcome == null) throw new IllegalArgumentException("outcome cannot be null");
        String key = requestId.toString();
        if (appliedActionRequests.size() >= MAX_APPLIED_ACTION_REQUESTS
                && !appliedActionRequests.containsKey(key)) {
            appliedActionRequests.remove(appliedActionRequests.keySet().iterator().next());
        }
        appliedActionRequests.put(key, fingerprint + "\n" + outcome);
    }

    /**
     * Durable companion-wage backstop — raw map for serde only; mutate via
     * {@link #recordCompanionWagePeriod}.
     */
    public Map<String, Long> getCompanionWagePeriods() { return companionWagePeriods; }
    public void setCompanionWagePeriods(Map<String, Long> periods) {
        this.companionWagePeriods = new LinkedHashMap<>();
        if (periods == null) return;
        periods.forEach((companionId, period) -> {
            if (companionId == null || companionId.isBlank() || period == null || period < 0) {
                throw new IllegalArgumentException("companion wage periods require non-blank ids and non-negative periods");
            }
            this.companionWagePeriods.put(companionId, period);
        });
        while (this.companionWagePeriods.size() > MAX_COMPANION_WAGE_PERIODS) {
            this.companionWagePeriods.remove(this.companionWagePeriods.keySet().iterator().next());
        }
    }

    /**
     * Records a charged wage period for one companion. Call inside the same
     * critical section as the deduction it keys so the marker and the charge
     * land in one durable save. Re-recording refreshes eviction recency —
     * actively charging companions are never evicted while dormant ones
     * (typically dismissed) age out first.
     */
    public void recordCompanionWagePeriod(UUID companionId, long period) {
        if (companionId == null) throw new IllegalArgumentException("companionId cannot be null");
        if (period < 0) throw new IllegalArgumentException("period cannot be negative");
        String key = companionId.toString();
        companionWagePeriods.remove(key); // LinkedHashMap.put does not refresh position
        if (companionWagePeriods.size() >= MAX_COMPANION_WAGE_PERIODS) {
            companionWagePeriods.remove(companionWagePeriods.keySet().iterator().next());
        }
        companionWagePeriods.put(key, period);
    }

    /** Last durably-recorded charged wage period for one companion, or {@code -1}. */
    public long chargedWagePeriod(UUID companionId) {
        Long recorded = companionId == null ? null : companionWagePeriods.get(companionId.toString());
        return recorded == null ? -1L : recorded;
    }

    /** Durable mailbox — newest-last. */
    public List<MailMessage> getMailbox() { return mailbox; }
    public void setMailbox(List<MailMessage> mailbox) {
        this.mailbox = new ArrayList<>();
        if (mailbox == null) return;
        for (MailMessage m : mailbox) {
            if (m == null || m.getId() == null) {
                throw new IllegalArgumentException("mailbox messages require a non-null id");
            }
            this.mailbox.add(m);
        }
    }

    /** Deep snapshot used to restore cached progression after a failed durable write. */
    public PlayerProgression copy() {
        PlayerProgression copy = new PlayerProgression(playerUuid);
        copy.questRevision = questRevision;
        copy.factionRevision = factionRevision;
        copy.quests = new HashMap<>();
        quests.forEach((id, state) -> copy.quests.put(id, state.copy()));
        copy.factionPoints = new HashMap<>(factionPoints);
        copy.visitedDialogueNodes = new HashSet<>(visitedDialogueNodes);
        copy.pendingQuestCompletions = new HashMap<>(pendingQuestCompletions);
        copy.deliveredQuestRewards = new HashMap<>();
        deliveredQuestRewards.forEach((id, keys) -> copy.deliveredQuestRewards.put(id, new HashSet<>(keys)));
        copy.mailbox = new ArrayList<>();
        for (MailMessage m : mailbox) copy.mailbox.add(m.copy());
        copy.unlockedTransportLocations = new HashSet<>(unlockedTransportLocations);
        copy.appliedActionRequests = new LinkedHashMap<>(appliedActionRequests);
        copy.companionWagePeriods = new LinkedHashMap<>(companionWagePeriods);
        copy.giftDays = new HashMap<>(giftDays);
        copy.lessons = copyOf(lessons);
        copy.teamId = teamId;
        copy.earnedExperience = earnedExperience;
        copy.foundRegions = new HashSet<>(foundRegions);
        copy.rewardChoices = new ArrayList<>(rewardChoices);
        copy.earnedTitles = new java.util.LinkedHashSet<>(earnedTitles);
        copy.wornTitle = wornTitle;
        copy.boards = copyOfBoards(boards);
        copy.dungeons = copyOfDungeons(dungeons);
        copy.lastRandomDungeon = lastRandomDungeon;
        copy.npcDefeats = new HashMap<>(npcDefeats);
        copy.bossDrops = copyOfDrops(bossDrops);
        copy.lastName = lastName;
        copy.pastBoardTasks = pastBoardTasks;
        copy.lastLevel = lastLevel;
        copy.lastCoins = lastCoins;
        copy.waitingCoins = waitingCoins;
        copy.hiddenFromRankings = hiddenFromRankings;
        copy.givenLooks = new HashMap<>(givenLooks);
        copy.checks = new LinkedHashMap<>(checks);
        return copy;
    }

    public void restoreFrom(PlayerProgression snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        if (!Objects.equals(playerUuid, snapshot.playerUuid)) {
            throw new IllegalArgumentException("Cannot restore progression from a different player");
        }
        questRevision = snapshot.questRevision;
        factionRevision = snapshot.factionRevision;
        quests = new HashMap<>();
        snapshot.quests.forEach((id, state) -> quests.put(id, state.copy()));
        factionPoints = new HashMap<>(snapshot.factionPoints);
        visitedDialogueNodes = new HashSet<>(snapshot.visitedDialogueNodes);
        pendingQuestCompletions = new HashMap<>(snapshot.pendingQuestCompletions);
        deliveredQuestRewards = new HashMap<>();
        snapshot.deliveredQuestRewards.forEach((id, keys) -> deliveredQuestRewards.put(id, new HashSet<>(keys)));
        mailbox = new ArrayList<>();
        for (MailMessage m : snapshot.mailbox) mailbox.add(m.copy());
        unlockedTransportLocations = new HashSet<>(snapshot.unlockedTransportLocations);
        appliedActionRequests = new LinkedHashMap<>(snapshot.appliedActionRequests);
        companionWagePeriods = new LinkedHashMap<>(snapshot.companionWagePeriods);
        giftDays = new HashMap<>(snapshot.giftDays);
        lessons = copyOf(snapshot.lessons);
        teamId = snapshot.teamId;
        earnedExperience = snapshot.earnedExperience;
        foundRegions = new HashSet<>(snapshot.foundRegions);
        rewardChoices = new ArrayList<>(snapshot.rewardChoices);
        earnedTitles = new java.util.LinkedHashSet<>(snapshot.earnedTitles);
        wornTitle = snapshot.wornTitle;
        boards = copyOfBoards(snapshot.boards);
        dungeons = copyOfDungeons(snapshot.dungeons);
        lastRandomDungeon = snapshot.lastRandomDungeon;
        npcDefeats = new HashMap<>(snapshot.npcDefeats);
        bossDrops = copyOfDrops(snapshot.bossDrops);
        lastName = snapshot.lastName;
        pastBoardTasks = snapshot.pastBoardTasks;
        lastLevel = snapshot.lastLevel;
        lastCoins = snapshot.lastCoins;
        waitingCoins = snapshot.waitingCoins;
        hiddenFromRankings = snapshot.hiddenFromRankings;
        givenLooks = new HashMap<>(snapshot.givenLooks);
        checks = new LinkedHashMap<>(snapshot.checks);
    }

    public synchronized Map<String, com.storynpcs.domain.check.CheckRecord> getChecks() { return new LinkedHashMap<>(checks); }

    public synchronized void setChecks(Map<String, com.storynpcs.domain.check.CheckRecord> checks) {
        this.checks = new LinkedHashMap<>();
        if (checks != null) checks.forEach(this::putCheck);
    }

    /** How the check of one answer last went, or null. */
    public synchronized com.storynpcs.domain.check.CheckRecord getCheck(String answer) { return checks.get(answer); }

    public synchronized void putCheck(String answer, com.storynpcs.domain.check.CheckRecord record) {
        if (answer == null || record == null) return;
        checks.remove(answer); // so that the order says how old they are
        checks.put(answer, record);
        if (checks.size() > MAX_CHECKS) checks.remove(checks.keySet().iterator().next());
    }

    /** @return how many were forgotten */
    public synchronized int forgetChecks(java.util.function.Predicate<String> answers) {
        int before = checks.size();
        checks.keySet().removeIf(answers);
        return before - checks.size();
    }

    public QuestProgressState getQuestState(NamespacedId questId) {
        return quests.computeIfAbsent(questId, QuestProgressState::new);
    }

    /**
     * Non-mutating variant of {@link #getQuestState(NamespacedId)} for read-only
     * paths (condition evaluation, views). Returns a detached default state for
     * an unstarted quest instead of inserting one into the persisted map.
     */
    public QuestProgressState peekQuestState(NamespacedId questId) {
        QuestProgressState state = quests.get(questId);
        return state != null ? state : new QuestProgressState(questId);
    }

    public int getFactionScore(NamespacedId factionId, int defaultPoints) {
        return factionPoints.getOrDefault(factionId, defaultPoints);
    }

    public void setFactionScore(NamespacedId factionId, int points) {
        int clamped = Math.max(-100_000, Math.min(100_000, points));
        factionPoints.put(factionId, clamped);
    }

    public void adjustFactionScore(NamespacedId factionId, int delta, int defaultPoints) {
        int current = getFactionScore(factionId, defaultPoints);
        long sum = (long) current + (long) delta;
        int clamped = (int) Math.max(-100_000, Math.min(100_000, sum));
        factionPoints.put(factionId, clamped);
    }

    /** Remove a faction standing entry entirely (target: faction 'remove' command). */
    public boolean removeFactionScore(NamespacedId factionId) {
        return factionPoints.remove(factionId) != null;
    }

    public void recordDialogueNodeVisit(String nodeId) {
        visitedDialogueNodes.add(nodeId);
    }

    public boolean hasVisitedDialogueNode(String nodeId) {
        return visitedDialogueNodes.contains(nodeId);
    }

    /**
     * Dialogue-scoped visit tracking: two dialogues may share a node id (e.g.
     * every graph conventionally has a {@code "start"} entry), so visits are
     * keyed {@code dialogueId#nodeId} to keep per-dialogue state distinct.
     * Bare-node-id entries written by older builds remain in the set and stay
     * readable through the unscoped accessors above.
     */
    /** Whether this player has opened the dialogue before. */
    public boolean hasSeenDialogue(NamespacedId dialogueId) {
        return visitedDialogueNodes.stream().anyMatch(visits(dialogueId));
    }

    /** Remove every visit marker scoped to one dialogue (target: dialog unmark-read). */
    public int clearDialogueVisits(NamespacedId dialogueId) {
        int before = visitedDialogueNodes.size();
        visitedDialogueNodes.removeIf(visits(dialogueId));
        return before - visitedDialogueNodes.size();
    }

    /**
     * An imported talk has one node for each dialog of CustomNPCs, named after it:
     * {@code cnpc:dialog_1#dialog_2} is dialog 2, reached from dialog 1.
     */
    private static java.util.function.Predicate<String> visits(NamespacedId dialogueId) {
        String prefix = dialogueId + "#";
        String node = "#" + dialogueId.getPath();
        return dialogueId.getNamespace().equals("cnpc")
                ? key -> key.startsWith(prefix) || key.startsWith("cnpc:") && key.endsWith(node)
                : key -> key.startsWith(prefix);
    }

    public void recordDialogueNodeVisit(NamespacedId dialogueId, String nodeId) {
        visitedDialogueNodes.add(dialogueId + "#" + nodeId);
    }

    public boolean hasVisitedDialogueNode(NamespacedId dialogueId, String nodeId) {
        return visitedDialogueNodes.contains(dialogueId + "#" + nodeId);
    }
}
