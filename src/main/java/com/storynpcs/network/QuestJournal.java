package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.panel.PlayerPanels.BossRow;
import com.storynpcs.domain.panel.PlayerPanels.EventRow;
import com.storynpcs.domain.panel.PlayerPanels.OfferRow;
import com.storynpcs.domain.panel.PlayerPanels.PlaceRow;
import com.storynpcs.domain.panel.PlayerPanels.QuestDetails;
import com.storynpcs.domain.panel.PlayerPanels.QuestLine;
import com.storynpcs.domain.panel.PlayerPanels.QuestLogView;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.domain.quest.GuideSpot;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.runtime.boss.BossLog;
import com.storynpcs.runtime.quest.QuestGuide;
import com.storynpcs.runtime.quest.QuestText;
import com.storynpcs.runtime.quest.QuestWorldTracker;
import com.storynpcs.runtime.worldevent.EventNews;
import com.storynpcs.service.PlayerPanelViews;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** What the journal of one player shows, written on the server. */
final class QuestJournal {

    /** Of each kind the closest ones, so that a huge world still fits into one message. */
    private static final int MAX_ROWS = 200;

    private QuestJournal() {}

    static QuestLogView of(StoryNpcs mod, ServerPlayer player, PlayerProgression progression) {
        QuestWorldTracker tracker = mod.getQuestWorldTracker();
        QuestGuide guide = tracker.guide();
        boolean arrows = guide.rules().arrows(); // without them nobody is told where anything is
        QuestLogView own = PlayerPanelViews.questLog(mod.getRegistry(), progression, (quest, state) ->
                details(mod, player, quest, state, state.getStatus() == QuestProgressState.Status.IN_PROGRESS
                        ? tracker.nextSpot(player, quest.getId()).orElse(null) : null));
        List<OfferRow> offers = guide.offers(player).stream().limit(MAX_ROWS)
                .map(o -> new OfferRow(o.quest().getId().toString(), QuestText.title(o.quest()).getString(),
                        o.giver().getDisplay().getName(),
                        details(mod, player, o.quest(), new QuestProgressState(o.quest().getId()), arrows ? o.spot() : null)))
                .toList();
        BossLog log = mod.getBossLog();
        List<BossRow> bosses = new ArrayList<>(guide.bosses(player).stream().limit(MAX_ROWS)
                .map(b -> log.withLog(player, b.npc(), new BossRow(b.npc().getId().toString(), b.npc().getDisplay().getName(),
                        b.npc().getDisplay().getTitle(), b.present(), arrows ? b.spot() : null)))
                .toList());
        log.gone(player, bosses.stream().map(BossRow::npcId).collect(Collectors.toSet())).stream()
                .limit(MAX_ROWS - bosses.size()).forEach(bosses::add);
        Set<String> open = new HashSet<>();
        mod.getApplicationService().listAvailableTransportLocations(player.getUUID())
                .forEach(place -> open.add(place.getId().toString()));
        List<PlaceRow> places = guide.places(player).stream().limit(MAX_ROWS)
                .map(p -> new PlaceRow(p.getId().toString(), p.getName(), open.contains(p.getId().toString()),
                        arrows ? QuestGuide.spotOf(p) : null))
                .toList();
        return new QuestLogView(own.quests(), own.pending(), own.revision(), offers, bosses, places,
                mod.getPlayerTitles().rowsFor(player),
                guide.events(player).stream().limit(MAX_ROWS).map(news -> row(mod, player, news, arrows)).toList(),
                mod.getDungeons().journal(player).stream().limit(MAX_ROWS).toList(),
                guide.followed(player));
    }

    private static EventRow row(StoryNpcs mod, ServerPlayer player, EventNews news, boolean arrows) {
        var registries = player.registryAccess();
        var event = news.event();
        return new EventRow(event.getId().toString(), event.getName(), Component.Serializer.toJson(news.when(), registries),
                news.isNow(), new QuestDetails(event.getAbout(),
                news.task() == null ? List.of() : List.of(new QuestLine(Component.Serializer.toJson(news.task(), registries), 0, 1)),
                QuestText.promised(news.rewards(), mod.getRegistry(), mod.getIntegrations()).stream()
                        .map(reward -> Component.Serializer.toJson(reward, registries)).toList(),
                arrows ? news.where() : null));
    }

    /** Readable objective and reward lines; sent as components so clients translate them. */
    private static QuestDetails details(StoryNpcs mod, ServerPlayer player, Quest quest,
                                        QuestProgressState state, GuideSpot where) {
        var registries = player.registryAccess();
        return new QuestDetails(quest.getDescription() == null ? "" : quest.getDescription(),
                mod.getQuestWorldTracker().logLines(player, quest, state).stream()
                        .map(l -> new QuestLine(Component.Serializer.toJson(l.text(), registries),
                                l.current(), l.required()))
                        .toList(),
                QuestText.rewards(quest, mod.getRegistry(), mod.getIntegrations()).stream()
                        .map(r -> Component.Serializer.toJson(r, registries)).toList(), where);
    }
}
