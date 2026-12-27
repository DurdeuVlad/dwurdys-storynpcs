package com.storynpcs.runtime.worldevent;

import com.storynpcs.StoryNpcs;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.worldevent.EventStart;
import com.storynpcs.domain.worldevent.EventState;
import com.storynpcs.domain.worldevent.WorldEvent;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.time.format.TextStyle;
import java.util.Locale;

/** What commands and screens say about an event. */
public final class EventText {

    private static final String KEY = "command.storynpcs.event.";

    private EventText() {}

    /** Seconds in the two largest units that say something. */
    public static Component span(long seconds) {
        long minutes = (seconds + 59) / 60;
        return minutes >= 2 * 24 * 60 ? PlayerText.of(KEY + "days", minutes / (24 * 60), minutes / 60 % 24)
                : minutes >= 60 ? PlayerText.of(KEY + "hours", minutes / 60, minutes % 60)
                : PlayerText.of(KEY + "minutes", minutes);
    }

    /** Whether it runs, and otherwise when it does. */
    public static Component status(StoryNpcs mod, MinecraftServer server, WorldEvent event) {
        WorldEvents events = mod.getWorldEvents();
        EventState state = events.state(event.getId()).orElseGet(EventState::new);
        if (state.isRunning()) {
            return PlayerText.of(KEY + "status.running", state.stage + 1, event.getStages().size(),
                    events.present(event.getId()).size()).withStyle(ChatFormatting.GREEN);
        }
        if (state.isOccupied()) return PlayerText.of(KEY + "status.occupied", state.left()).withStyle(ChatFormatting.RED);
        if (!ServerSettings.EVENTS_ENABLED.get()) return PlayerText.of(KEY + "status.switched_off").withStyle(ChatFormatting.GRAY);
        if (!event.isEnabled()) return PlayerText.of(KEY + "status.off").withStyle(ChatFormatting.GRAY);
        if (event.getStarts().isEmpty()) return PlayerText.of(KEY + "status.by_hand");
        if (!ServerSettings.EVENTS_BY_THEMSELVES.get()) return PlayerText.of(KEY + "status.not_by_themselves");
        return events.next(server, event)
                .<Component>map(next -> PlayerText.of(KEY + "status.next", span(next.seconds())))
                .orElseGet(() -> PlayerText.of(KEY + (event.getStarts().stream()
                        .anyMatch(start -> start.getWhen() == EventStart.When.NEAR) ? "status.near" : "status.never")));
    }

    public static Component start(EventStart start) {
        String key = KEY + "when." + start.getWhen().name().toLowerCase(Locale.ROOT);
        Component when = switch (start.getWhen()) {
            case GAME_TIME -> PlayerText.of(key, start.getAt());
            case REAL_TIME -> start.getDays().isEmpty() ? PlayerText.of(key, start.getAt())
                    : PlayerText.of(key + "_days", start.getAt(), String.join(", ", start.getDays().stream()
                            .map(day -> day.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)).toList()));
            case EVERY -> PlayerText.of(key, start.getMinutes());
            case NEAR -> PlayerText.of(key);
        };
        return start.getChancePercent() == 100 ? when : PlayerText.of(KEY + "when.chance", when, start.getChancePercent());
    }

    /** Why an event could not begin. */
    public static Component refusal(WorldEvent event, WorldEvents.Attempt attempt) {
        return PlayerText.of(KEY + "refused." + attempt.outcome().name().toLowerCase(Locale.ROOT), event.getName(),
                attempt.detail());
    }
}
