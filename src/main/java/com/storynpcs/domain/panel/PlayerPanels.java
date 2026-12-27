package com.storynpcs.domain.panel;

import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.quest.GuideSpot;

import java.util.List;

/**
 * Server-issued player-panel view models (issue #150). These records are the
 * serialized contract pushed to the client — the client renders them verbatim
 * and never mutates them. All fields are plain data so Jackson round-trips
 * them through the panel payload's JSON channel.
 *
 * <p>Panels: {@link QuestLogView}, {@link FactionPanelView}, {@link MailView},
 * {@link TransportView} — the four surfaces backed by live progression/state
 * today (per-screen AC). Stale views are harmless by construction: the server
 * re-authorizes every committed action against the current session and live
 * progression state, and a panel/role switch rotates the session token, which
 * fails the old screen's commits closed.
 */
public final class PlayerPanels {

    /** Quest log entry: definition title resolved server-side + durable status. */
    public record QuestRow(String questId, String title, String status,
                           List<String> objectives, boolean pendingCompletion,
                           QuestDetails details) {}

    /** One objective; {@code text} is a serialized chat component. */
    public record QuestLine(String text, int current, int required) {}

    /**
     * What the journal shows for a selected quest; rewards are serialized components.
     *
     * @param where the place of the next step, or null when nobody can tell
     */
    public record QuestDetails(String description, List<QuestLine> lines, List<String> rewards, GuideSpot where) {
        public static final QuestDetails EMPTY = new QuestDetails("", List.of(), List.of(), null);
    }

    /** A quest the player can start now. {@code giver} is the name of the NPC to talk to. */
    public record OfferRow(String questId, String title, String giver, QuestDetails details) {}

    /**
     * @param present false while it is beaten and has not come back yet
     * @param gone    whether it is nowhere now, and only the log of the player knows it
     * @param defeats how often the player beat it
     * @param drops   the items of its log; empty when it drops nothing or the server keeps no log
     */
    public record BossRow(String npcId, String name, String title, boolean present, GuideSpot where,
                          boolean gone, int defeats, List<DropRow> drops) {

        public BossRow {
            drops = drops == null ? List.of() : drops;
        }

        public BossRow(String npcId, String name, String title, boolean present, GuideSpot where) {
            this(npcId, name, title, present, where, false, 0, null);
        }

        public static BossRow gone(String npcId, String name, String title) {
            return new BossRow(npcId, name, title, false, null, true, 0, null);
        }

        public BossRow withLog(int times, List<DropRow> log) {
            return new BossRow(npcId, name, title, present, where, gone, times, log);
        }
    }

    /**
     * One item in the log of a boss.
     *
     * @param item          as in {@link ItemKind#of}; empty when the player is not told what it is
     * @param found         how many the player picked up, 0 for an empty slot
     * @param chancePercent 0 when the server does not tell
     */
    public record DropRow(String item, int found, int chancePercent) {}

    /** @param open whether the player can already travel there */
    public record PlaceRow(String locationId, String name, boolean open, GuideSpot where) {}

    /**
     * An event that goes on, or comes.
     *
     * @param when    a serialized component, such as "in 35 min"
     * @param details what it is about, what is to do now, and what there is to win
     */
    public record EventRow(String eventId, String name, String when, boolean now, QuestDetails details) {}

    /**
     * A dungeon that the player has heard of.
     *
     * @param best      the shortest time in seconds; 0 when they never finished it
     * @param canOpen   whether its window opens from the journal
     * @param details   what it is about, one line for each difficulty, and what is in the chest
     */
    public record DungeonRow(String dungeonId, String name, int players, int best, boolean canOpen, QuestDetails details) {}

    /** Pending-completion intent row (P5-5 recovered outcome surfacing). */
    public record PendingQuestRow(String questId, long stateRevision) {}

    /**
     * The journal: the player's own quests, and what else they can do now.
     *
     * @param following what the player is being led to, as in {@code QuestGuide}; empty for nothing
     */
    public record QuestLogView(List<QuestRow> quests, List<PendingQuestRow> pending, long revision,
                               List<OfferRow> offers, List<BossRow> bosses, List<PlaceRow> places,
                               List<TitleRow> titles, List<EventRow> events,
                               List<DungeonRow> dungeons, String following) {

        public QuestLogView {
            offers = offers == null ? List.of() : offers;
            bosses = bosses == null ? List.of() : bosses;
            places = places == null ? List.of() : places;
            titles = titles == null ? List.of() : titles;
            events = events == null ? List.of() : events;
            dungeons = dungeons == null ? List.of() : dungeons;
            following = following == null ? "" : following;
        }

        public QuestLogView(List<QuestRow> quests, List<PendingQuestRow> pending, long revision) {
            this(quests, pending, revision, null, null, null, null, null, null, null);
        }
    }

    /**
     * A title that the player has, or can still earn.
     *
     * @param about how to earn it, as its author wrote it
     */
    public record TitleRow(String titleId, String name, int color, String about, boolean earned, boolean worn,
                           boolean hidden) {}

    /** Faction standing row: authored thresholds classify the player's points. */
    public record FactionRow(String factionId, String name, int points,
                             String standing, int color) {}

    public record FactionPanelView(List<FactionRow> factions, long revision) {}

    /** Mailbox row — full body included (mailbox is capacity-bounded). */
    public record MailRow(String id, String sender, String subject, String body,
                          long deliveredAtEpochMillis, boolean read) {}

    /** @param fee what a letter costs at the postman where the mailbox was opened; 0 elsewhere */
    /** {@code longestLetter} counts characters; 0 means that the player cannot write at all. */
    public record MailView(List<MailRow> messages, int fee, ItemKind feeItem, int longestLetter) {}

    /** Transport destination row — only destinations visible to the player. */
    public record TransportRow(String id, String name, String dimensionId,
                               double x, double y, double z, int fee, ItemKind feeItem,
                               boolean unlocked) {}

    public record TransportView(List<TransportRow> destinations) {}

    /** Companion row (GuiNpcCompanion* parity): read view of a hired NPC. */
    public record CompanionRow(String entityUuid, String name,
                               double health, double maxHealth,
                               String stageId, int talentCount, int carryCapacity,
                               boolean paused, String state,
                               int wageAmount, ItemKind wageItem, int wageIntervalTicks) {}

    /** {@code focusUuid}: the companion the panel was opened at, may be empty. */
    public record CompanionView(List<CompanionRow> companions, String focusUuid) {}

    /** What a player in the party window is to the one who looks at it. */
    public enum PartyRowKind { INVITES_YOU, SELF, MEMBER, NEARBY, INVITED }

    public record PartyRow(PartyRowKind kind, String uuid, String name, boolean leader, boolean online) {}

    /**
     * @param leads     whether the viewer may invite, remove and choose the leader
     * @param external  the party is made in FTB Teams and can only be changed there
     * @param range     how near, in blocks, members have to be to share a quest
     * @param focusUuid the player the window was opened at, may be empty
     */
    public record PartyView(List<PartyRow> rows, boolean leads, boolean external, int range, String focusUuid) {}

    /** Follower hire candidate (GuiNpcFollowerHire parity). */
    public record HireRow(String entityUuid, String name,
                          int wageAmount, ItemKind wageItem, int wageIntervalTicks) {}

    /** {@code focusUuid}: the NPC the panel was opened at, may be empty. */
    public record HireView(List<HireRow> candidates, String focusUuid) {}

    /**
     * Achievement row (GuiAchievement equivalent — the target's achievement
     * page has no vanilla-achievement counterpart, so StoryNPCs surfaces
     * earned progress: completed quests, standings, hired companions).
     */
    public record AchievementRow(String id, String title, String detail) {}

    public record AchievementView(List<AchievementRow> rows) {}

    /** Carpentry bench row (GuiNpcCarpentryBench parity): recipe + craft commit. */
    public record CarpentryRow(String id, String group, String outputItemId,
                               int outputCount, boolean shapeless,
                               List<String> ingredientSummary, String name) {
        public CarpentryRow(String id, String group, String outputItemId, int outputCount, boolean shapeless,
                            List<String> ingredientSummary) {
            this(id, group, outputItemId, outputCount, shapeless, ingredientSummary, "");
        }
    }

    public record CarpentryView(List<CarpentryRow> recipes) {}

    private PlayerPanels() {}

    /**
     * One lesson of a trainer. {@code gives} and {@code locked} are components as JSON, so that clients
     * translate them; a blank {@code locked} means that the player can have it.
     */
    public record LessonRow(String id, String title, String gives, ItemKind priceItem, int price, int priceLevels,
                            String locked) {}

    /** @param answer what came of the last click, as a component in JSON; blank when the window opens */
    public record TrainerView(String trainer, String answer, List<LessonRow> lessons) {}

    /** A part of a price, and how much of it the player has. */
    public record CostRow(ItemKind item, int count, int held) {}

    /**
     * One item that a blacksmith could upgrade. Texts are components as JSON.
     *
     * @param slot       of the player's inventory
     * @param offer      sent back to have it done, so that the player gets what they saw; blank when
     *                   this blacksmith can't make the item better
     * @param risk       what a failed try does, the name of an {@code UpgradeStep.OnFail}; blank when it can't fail
     * @param protection what keeps the item from harm, or null when there is no such thing here
     * @param canProtect whether the player has that too, beside the price
     * @param changes    what the next level makes better
     * @param locked     why the player can't have it now; blank when they can
     * @param condition  what they still have to do or be, whatever it costs; blank when nothing
     */
    public record GearRow(int slot, String offer, int level, int chance, String risk, List<CostRow> costs,
                          CostRow protection, boolean canProtect, List<String> changes, String locked, String condition) {}

    /**
     * @param answer    as in {@link TrainerView}
     * @param failBonus percent by which each failed try makes the next one likelier
     */
    public record SmithView(String smith, String answer, int failBonus, List<GearRow> gear) {}
}
