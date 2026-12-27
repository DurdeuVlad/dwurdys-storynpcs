package com.storynpcs.service;

import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.faction.Faction;
import com.storynpcs.domain.panel.PlayerPanels;
import com.storynpcs.domain.panel.PlayerPanels.FactionPanelView;
import com.storynpcs.domain.panel.PlayerPanels.FactionRow;
import com.storynpcs.domain.panel.PlayerPanels.MailRow;
import com.storynpcs.domain.panel.PlayerPanels.MailView;
import com.storynpcs.domain.panel.PlayerPanels.PendingQuestRow;
import com.storynpcs.domain.panel.PlayerPanels.QuestLogView;
import com.storynpcs.domain.panel.PlayerPanels.QuestRow;
import com.storynpcs.domain.panel.PlayerPanels.TransportRow;
import com.storynpcs.domain.panel.PlayerPanels.TransportView;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.domain.transport.TransportLocation;
import com.storynpcs.yaml.DefinitionRegistry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Server-side builders for the player-panel views (issue #150). Every row is
 * resolved here — quest titles come from the definition registry, standings
 * from authored faction thresholds, mailbox rows from the durable progression
 * record — so the client renders server truth and cannot fabricate contents.
 * Views carry a revision so a stale screen can fail closed.
 */
public final class PlayerPanelViews {

    /** Panel ids used by the payload discriminator and session kind. */
    public static final String PANEL_QUEST_LOG = "quest_log";
    public static final String PANEL_FACTIONS = "factions";
    public static final String PANEL_MAIL = "mail";
    public static final String PANEL_TRANSPORT = "transport";

    public static final String PANEL_PARTY = "party";
    public static final String PANEL_COMPANIONS = "companions";
    public static final String PANEL_FOLLOWER_HIRE = "follower_hire";
    public static final String PANEL_ACHIEVEMENTS = "achievements";
    public static final String PANEL_CARPENTRY = "carpentry";

    /** Opens only at a trainer. */
    public static final String PANEL_TRAINER = "trainer";
    public static final String PANEL_BLACKSMITH = "blacksmith";

    public static final Set<String> PANEL_IDS =
            Set.of(PANEL_QUEST_LOG, PANEL_FACTIONS, PANEL_MAIL, PANEL_TRANSPORT,
                    PANEL_PARTY, PANEL_COMPANIONS, PANEL_FOLLOWER_HIRE, PANEL_ACHIEVEMENTS, PANEL_CARPENTRY,
                    PANEL_TRAINER, PANEL_BLACKSMITH);

    /**
     * Quest log (GuiQuestLog parity): every quest the player has state for,
     * sorted by status then title; pending completions surface separately so a
     * recovered/replayable intent is visible instead of a stuck IN_PROGRESS row.
     */
    public static QuestLogView questLog(DefinitionRegistry registry,
                                        PlayerProgression progression) {
        return questLog(registry, progression, (quest, state) -> PlayerPanels.QuestDetails.EMPTY);
    }

    public static QuestLogView questLog(DefinitionRegistry registry,
                                        PlayerProgression progression,
                                        java.util.function.BiFunction<com.storynpcs.domain.quest.Quest,
                                                QuestProgressState, PlayerPanels.QuestDetails> details) {
        Objects.requireNonNull(progression, "progression");
        // Snapshot every mutable field under the progression monitor —
        // getObjectiveCounts() returns the live inner map, so copying only the
        // outer map would still race a concurrent increment.
        Map<NamespacedId, QuestProgressState> states;
        Map<NamespacedId, com.storynpcs.domain.progression.PendingQuestCompletion> pending;
        Map<NamespacedId, List<String>> objectiveLines = new java.util.HashMap<>();
        Map<NamespacedId, QuestProgressState.Status> statuses = new java.util.HashMap<>();
        Map<NamespacedId, PlayerPanels.QuestDetails> questDetails = new java.util.HashMap<>();
        long questRevision;
        synchronized (progression) {
            states = Map.copyOf(progression.getQuests());
            pending = Map.copyOf(progression.getPendingQuestCompletions());
            questRevision = progression.getQuestRevision();
            for (Map.Entry<NamespacedId, QuestProgressState> e : states.entrySet()) {
                var state = e.getValue();
                if (state == null) continue;
                statuses.put(e.getKey(), state.getStatus());
                if (registry != null) {
                    registry.getQuest(e.getKey()).ifPresent(q ->
                            questDetails.put(e.getKey(), details.apply(q, state)));
                }
                var counts = state.getObjectiveCounts();
                objectiveLines.put(e.getKey(), counts == null ? List.of()
                        : counts.entrySet().stream()
                                .map(o -> o.getKey() + ": " + o.getValue())
                                .sorted()
                                .toList());
            }
        }
        List<QuestRow> rows = new ArrayList<>();
        for (Map.Entry<NamespacedId, QuestProgressState> e : states.entrySet()) {
            var status = statuses.get(e.getKey());
            if (status == null || status == QuestProgressState.Status.NOT_STARTED) {
                continue;
            }
            // A task of a quest board that its owner has taken away has no name any more.
            if (registry != null && com.storynpcs.domain.board.BoardRolls.isRoll(e.getKey())
                    && registry.getQuest(e.getKey()).isEmpty()) continue;
            String title = registry != null
                    ? registry.getQuest(e.getKey()).map(q -> q.getTitle()).orElse(e.getKey().toString())
                    : e.getKey().toString();
            rows.add(new QuestRow(e.getKey().toString(), title,
                    status.name(), objectiveLines.getOrDefault(e.getKey(), List.of()),
                    pending.containsKey(e.getKey()),
                    questDetails.getOrDefault(e.getKey(), PlayerPanels.QuestDetails.EMPTY)));
        }
        rows.sort(Comparator.comparing(QuestRow::status).thenComparing(QuestRow::title));
        List<PendingQuestRow> pendingRows = pending.entrySet().stream()
                .map(e -> new PendingQuestRow(e.getKey().toString(),
                        e.getValue() == null ? 0L : e.getValue().questStateRevision()))
                .sorted(Comparator.comparing(PendingQuestRow::questId))
                .toList();
        return new QuestLogView(rows, pendingRows, questRevision);
    }

    /**
     * Faction panel (InventoryTabFactions parity): every authored faction with
     * the player's points and the standing the authored thresholds produce.
     */
    public static FactionPanelView factionPanel(DefinitionRegistry registry,
                                                PlayerProgression progression) {
        Objects.requireNonNull(progression, "progression");
        Map<NamespacedId, Integer> points;
        long factionRevision;
        synchronized (progression) {
            points = Map.copyOf(progression.getFactionPoints());
            factionRevision = progression.getFactionRevision();
        }
        List<FactionRow> rows = new ArrayList<>();
        if (registry != null) {
            for (Faction faction : registry.getAllFactions()) {
                int pts = points.getOrDefault(faction.getId(), faction.getDefaultPoints());
                rows.add(new FactionRow(faction.getId().toString(), faction.getName(),
                        pts, faction.getStandingForPoints(pts).name(), faction.getColor()));
            }
        }
        rows.sort(Comparator.comparing(FactionRow::name));
        return new FactionPanelView(rows, factionRevision);
    }

    /** Mailbox view — newest first (the durable list is newest-last). {@code postman} is null away from one. */
    public static MailView mail(
            List<com.storynpcs.domain.progression.MailMessage> mailbox,
            com.storynpcs.domain.role.social.PostmanRole postman) {
        List<MailRow> rows = (mailbox == null ? List.<com.storynpcs.domain.progression.MailMessage>of() : mailbox)
                .stream()
                .map(m -> new MailRow(m.getId().toString(), m.getSender(), m.getSubject(),
                        m.getBody(), m.getDeliveredAtEpochMillis(), m.isRead()))
                .collect(Collectors.toCollection(ArrayList::new));
        java.util.Collections.reverse(rows); // newest first for display
        return new MailView(List.copyOf(rows), postman == null ? 0 : postman.getFeePerMessage(),
                postman == null ? com.storynpcs.domain.common.ItemKind.EMERALD : postman.getFeeItem(),
                ServerSettings.MAIL_BETWEEN_PLAYERS.get() ? ServerSettings.MAIL_MAX_LETTER_LENGTH.get().intValue() : 0);
    }

    /** Transport picker (GuiTransportSelection parity): visible destinations with the unlocked flag resolved server-side. */
    public static TransportView transport(List<TransportLocation> visible,
                                          Set<NamespacedId> unlocked) {
        return transport(visible, unlocked, null);
    }

    /** {@code via} is the transporter that sells the trips and may ask its own fee, or null. */
    public static TransportView transport(List<TransportLocation> visible,
                                          Set<NamespacedId> unlocked,
                                          com.storynpcs.domain.role.transporter.TransporterRole via) {
        List<TransportRow> rows = (visible == null ? List.<TransportLocation>of() : visible)
                .stream()
                .map(l -> new TransportRow(l.getId().toString(), l.getName(),
                        l.getDimensionId() == null ? "" : l.getDimensionId().toString(),
                        l.getX(), l.getY(), l.getZ(), via == null ? l.getFee() : via.effectiveFee(l.getFee()),
                        via == null ? l.getFeeItem() : via.effectiveFeeItem(l.getFeeItem()),
                        unlocked != null && unlocked.contains(l.getId())))
                .sorted(Comparator.comparing(TransportRow::name))
                .toList();
        return new TransportView(rows);
    }

    /**
     * Companions panel (GuiNpcCompanion* parity): rows are built by the caller
     * from a live entity scan — this method only sorts/records them so the
     * entity-free surface stays unit-testable.
     */
    public static PlayerPanels.CompanionView companions(
            List<PlayerPanels.CompanionRow> scanned) {
        return companions(scanned, "");
    }

    public static PlayerPanels.CompanionView companions(
            List<PlayerPanels.CompanionRow> scanned, String focusUuid) {
        List<PlayerPanels.CompanionRow> rows = (scanned == null
                ? List.<PlayerPanels.CompanionRow>of() : scanned).stream()
                .sorted(Comparator.comparing(PlayerPanels.CompanionRow::name,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        return new PlayerPanels.CompanionView(rows, focusUuid == null ? "" : focusUuid);
    }

    /** Follower-hire candidates near the player — caller performs the scan. */
    public static PlayerPanels.HireView followerHire(
            List<PlayerPanels.HireRow> candidates) {
        return followerHire(candidates, "");
    }

    public static PlayerPanels.HireView followerHire(
            List<PlayerPanels.HireRow> candidates, String focusUuid) {
        List<PlayerPanels.HireRow> rows = (candidates == null
                ? List.<PlayerPanels.HireRow>of() : candidates).stream()
                .sorted(Comparator.comparing(PlayerPanels.HireRow::name,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        return new PlayerPanels.HireView(rows, focusUuid == null ? "" : focusUuid);
    }

    /**
     * Achievement view (GuiAchievement equivalent): earned progress — completed
     * quests (titles resolved server-side), faction standings, hired
     * companions — surfaced as read-only rows.
     */
    public static PlayerPanels.AchievementView achievements(
            DefinitionRegistry registry, PlayerProgression progression,
            int hiredCompanionCount) {
        Objects.requireNonNull(progression, "progression");
        Map<NamespacedId, QuestProgressState> states;
        Map<NamespacedId, Integer> points;
        synchronized (progression) {
            states = Map.copyOf(progression.getQuests());
            points = Map.copyOf(progression.getFactionPoints());
        }
        List<PlayerPanels.AchievementRow> rows = new ArrayList<>();
        for (var e : states.entrySet()) {
            if (e.getValue() == null
                    || e.getValue().getStatus() != QuestProgressState.Status.COMPLETED) {
                continue;
            }
            String title = registry != null
                    ? registry.getQuest(e.getKey()).map(q -> q.getTitle()).orElse(e.getKey().toString())
                    : e.getKey().toString();
            rows.add(new PlayerPanels.AchievementRow(
                    "quest:" + e.getKey(), title, "quest completed"));
        }
        if (registry != null) {
            for (var f : registry.getAllFactions()) {
                int pts = points.getOrDefault(f.getId(), f.getDefaultPoints());
                var standing = f.getStandingForPoints(pts);
                if (standing == com.storynpcs.domain.faction.FactionStanding.FRIENDLY) {
                    rows.add(new PlayerPanels.AchievementRow(
                            "faction:" + f.getId(), f.getName(),
                            "friendly standing (" + pts + ")"));
                }
            }
        }
        for (int i = 0; i < hiredCompanionCount; i++) {
            rows.add(new PlayerPanels.AchievementRow(
                    "companion:" + i, "Companion hired", "a follower serves you"));
        }
        rows.sort(Comparator.comparing(PlayerPanels.AchievementRow::id));
        return new PlayerPanels.AchievementView(rows);
    }

    /** Carpentry bench view (GuiNpcCarpentryBench parity): all authored recipes. */
    public static PlayerPanels.CarpentryView carpentry(
            List<com.storynpcs.creator.recipe.CarpentryRecipe> recipes) {
        List<PlayerPanels.CarpentryRow> rows = (recipes == null
                ? List.<com.storynpcs.creator.recipe.CarpentryRecipe>of() : recipes).stream()
                .map(r -> new PlayerPanels.CarpentryRow(
                        r.getId() == null ? "?" : r.getId().toString(),
                        r.getGroupId() == null ? "" : r.getGroupId().toString(),
                        r.getOutputItemId(), r.getOutputCount(), r.isShapeless(),
                        com.storynpcs.creator.recipe.CarpentryBench.ingredientSummary(r), r.getName()))
                .sorted(Comparator.comparing(PlayerPanels.CarpentryRow::id))
                .toList();
        return new PlayerPanels.CarpentryView(rows);
    }

    private PlayerPanelViews() {}
}
