package com.storynpcs.ai.combat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The players who took part in the fight against one NPC, so that all of them can get their reward. */
public final class FightLog {

    private final Map<UUID, Long> lastSeen = new HashMap<>();

    public void note(UUID player, long now) {
        lastSeen.put(player, now);
    }

    public boolean isEmpty() {
        return lastSeen.isEmpty();
    }

    /** Who did nothing for {@code memoryTicks} is not part of the fight any more. */
    public List<UUID> fighters(long now, long memoryTicks) {
        lastSeen.values().removeIf(seen -> now - seen > memoryTicks);
        return List.copyOf(lastSeen.keySet());
    }

    /** Everybody who took part, however long ago. */
    public List<UUID> everybody() {
        return List.copyOf(lastSeen.keySet());
    }

    public void clear() {
        lastSeen.clear();
    }
}
