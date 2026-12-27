package com.storynpcs.client.gui.player;

import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.domain.panel.PlayerPanels.QuestDetails;
import com.storynpcs.domain.panel.PlayerPanels.QuestLogView;
import com.storynpcs.domain.panel.PlayerPanels.QuestRow;
import com.storynpcs.domain.panel.PlayerPanels.TitleRow;
import com.storynpcs.domain.quest.GuideSpot;
import com.storynpcs.runtime.quest.QuestGuide;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A page of the journal, and what is written on it. */
public enum JournalPage {
    QUESTS, EVENTS, DUNGEONS, BOSSES, PLACES, TITLES;

    /**
     * One line of a page.
     *
     * @param key       what it is, as {@link QuestGuide} names it, or the id of a title or dungeon; null for the headline of a group
     * @param title     the name, or which group begins here
     * @param note      a word about its state, or null
     * @param when      when it comes, as a serialized component, or null
     * @param giver     who gives the quest, or null
     * @param canFollow whether the player can be led there, or into the dungeon
     */
    public record Row(String key, String title, int color, String note, String when, String giver,
                      Component about, QuestDetails details, GuideSpot where, boolean canFollow) {

        private static Row group(String name) {
            return new Row(null, name, UiTheme.TEXT_MUTED, null, null, null, null, null, null, false);
        }
    }

    public String key() { return name().toLowerCase(Locale.ROOT); }

    /** The pages worth a tab: a server without bosses, or one that keeps them to itself, has no page for them. */
    public static List<JournalPage> of(QuestLogView view) {
        return java.util.Arrays.stream(values()).filter(page -> page == QUESTS || !page.rows(view).isEmpty()).toList();
    }

    /** How much there is to do; what is done does not count. */
    public int count(QuestLogView view) {
        return switch (this) {
            case QUESTS -> (int) quests(view).stream().filter(JournalPage::isRunning).count() + view.offers().size();
            case EVENTS -> view.events().size();
            case DUNGEONS -> view.dungeons().size();
            case BOSSES -> view.bosses().size();
            case PLACES -> view.places().size();
            case TITLES -> (int) view.titles().stream().filter(TitleRow::earned).count();
        };
    }

    public List<Row> rows(QuestLogView view) {
        List<Row> rows = new ArrayList<>();
        switch (this) {
            case QUESTS -> {
                addGroup(rows, "running", quests(view).stream().filter(JournalPage::isRunning)
                        .map(JournalPage::own).toList());
                addGroup(rows, "offers", view.offers().stream().map(o -> new Row(QuestGuide.QUEST + o.questId(),
                        o.title(), UiTheme.TEXT, null, null, o.giver(), null, o.details(), o.details().where(),
                        o.details().where() != null)).toList());
                // A quest that can be started again is listed once, where it can be started.
                addGroup(rows, "done", quests(view).stream().filter(q -> !isRunning(q)
                                && view.offers().stream().noneMatch(o -> o.questId().equals(q.questId())))
                        .map(JournalPage::own).toList());
            }
            case EVENTS -> {
                addGroup(rows, "now", events(view, true));
                addGroup(rows, "coming", events(view, false));
            }
            case DUNGEONS -> view.dungeons().forEach(d -> rows.add(new Row(d.dungeonId(), d.name(),
                    d.best() > 0 ? UiTheme.SUCCESS : UiTheme.TEXT, null, null, null,
                    d.players() == 0 ? null : Component.translatable("gui.storynpcs.quest_log.dungeon.players", d.players()),
                    d.details(), null, d.canOpen())));
            case BOSSES -> view.bosses().forEach(b -> rows.add(new Row(QuestGuide.NPC + b.npcId(), b.name(),
                    b.present() ? UiTheme.TEXT : UiTheme.TEXT_MUTED, b.present() ? null : b.gone() ? "gone" : "beaten", null, null,
                    b.title() == null || b.title().isBlank() ? null : Component.literal(b.title()),
                    null, b.where(), b.where() != null && !b.gone())));
            case PLACES -> view.places().forEach(p -> rows.add(new Row(QuestGuide.PLACE + p.locationId(), p.name(),
                    p.open() ? UiTheme.TEXT : UiTheme.TEXT_MUTED, p.open() ? null : "not_found", null, null,
                    Component.translatable("gui.storynpcs.quest_log.place." + (p.open() ? "open" : "closed")),
                    null, p.where(), p.where() != null)));
            case TITLES -> {
                addGroup(rows, "earned", titles(view, true));
                addGroup(rows, "to_earn", titles(view, false));
            }
        }
        return rows;
    }

    private static List<QuestRow> quests(QuestLogView view) {
        return view.quests() == null ? List.of() : view.quests();
    }

    private static List<Row> titles(QuestLogView view, boolean earned) {
        return view.titles().stream().filter(title -> title.earned() == earned)
                .map(title -> new Row(title.titleId(), title.name(), earned ? title.color() : UiTheme.TEXT_MUTED,
                        title.worn() ? "worn" : null, null, null,
                        title.about().isBlank() ? null : Component.literal(title.about()), null, null, false)).toList();
    }

    private static List<Row> events(QuestLogView view, boolean now) {
        return view.events().stream().filter(event -> event.now() == now)
                .map(event -> new Row(QuestGuide.EVENT + event.eventId(), event.name(), now ? UiTheme.WARNING : UiTheme.TEXT,
                        null, event.when(), null, null, event.details(), event.details().where(),
                        event.details().where() != null)).toList();
    }

    private static boolean isRunning(QuestRow quest) { return "IN_PROGRESS".equals(quest.status()); }

    private static Row own(QuestRow quest) {
        boolean running = isRunning(quest);
        String note = quest.pendingCompletion() ? "pending" : "FAILED".equals(quest.status()) ? "failed" : null;
        return new Row(QuestGuide.QUEST + quest.questId(), quest.title(),
                running ? UiTheme.WARNING : "FAILED".equals(quest.status()) ? UiTheme.DANGER : UiTheme.SUCCESS,
                note, null, null, null, quest.details(), quest.details() == null ? null : quest.details().where(), running);
    }

    private static void addGroup(List<Row> rows, String name, List<Row> group) {
        if (group.isEmpty()) return;
        rows.add(Row.group(name));
        rows.addAll(group);
    }
}
