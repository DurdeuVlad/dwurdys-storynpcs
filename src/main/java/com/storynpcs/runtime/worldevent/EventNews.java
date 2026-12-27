package com.storynpcs.runtime.worldevent;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.quest.GuideSpot;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.worldevent.EventState;
import com.storynpcs.domain.worldevent.WorldEvent;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * What players may know about an event: what is to do now, or when it comes.
 *
 * @param when  a few words, such as "in 35 min"
 * @param task  what is to do; null when it is not going on
 * @param rewards what there is to win now
 * @param where null when nobody knows yet
 */
public record EventNews(WorldEvent event, Component when, Component task, boolean isNow, long seconds,
                        List<QuestReward> rewards, GuideSpot where) {

    private static final String KEY = "gui.storynpcs.quest_log.event.";

    /** Those that are going on, and then those whose time is known, the soonest first. */
    public static List<EventNews> of(StoryNpcs mod, MinecraftServer server) {
        return mod.getRegistry().getAllEvents().stream().map(event -> of(mod, server, event)).filter(Objects::nonNull)
                .sorted(Comparator.comparing((EventNews news) -> !news.isNow()).thenComparingLong(EventNews::seconds)
                        .thenComparing(news -> news.event().getName())).toList();
    }

    private static EventNews of(StoryNpcs mod, MinecraftServer server, WorldEvent event) {
        WorldEvents events = mod.getWorldEvents();
        Optional<GuideSpot> now = events.spot(event.getId());
        if (now.isPresent()) {
            boolean occupied = events.state(event.getId()).filter(EventState::isOccupied).isPresent();
            return new EventNews(event, PlayerText.of(KEY + (occupied ? "occupied" : "now")),
                    events.task(event.getId()).orElse(null), true, 0,
                    WorldEvents.rewards(event, occupied ? EventState.Owed.FREED : EventState.Owed.WON), now.get());
        }
        if (event.isSecret()) return null;
        return events.next(server, event).map(next -> new EventNews(event,
                PlayerText.of(KEY + (next.start().getChancePercent() < 100 ? "perhaps_in" : "in"),
                        EventText.span(next.seconds())), null, false, next.seconds(), event.getRewards(),
                events.place(server, event).orElse(null))).orElse(null);
    }
}
