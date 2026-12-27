package com.storynpcs.api.event;

import com.storynpcs.domain.common.NamespacedId;

import java.util.List;
import java.util.UUID;

/**
 * Something happened in one copy of a dungeon.
 *
 * @param run        the same for everything that happens in one copy
 * @param difficulty the key of the difficulty
 * @param room       the room that is on, counted from 1
 * @param players    those who are in it now
 * @param seconds    since it began
 */
public record DungeonEvent(UUID run, NamespacedId dungeonId, String difficulty, What what, int room, List<UUID> players,
                           int seconds) implements StoryNpcsEvent {

    public DungeonEvent { players = List.copyOf(players); }

    public enum What {
        STARTED,
        /** A room began. */
        ROOM,
        /** Somebody was beaten and came back at the checkpoint. */
        PLAYER_BEATEN,
        WON,
        LOST,
        /** It ended without a result, by a command or because everybody left. */
        CANCELLED
    }
}
