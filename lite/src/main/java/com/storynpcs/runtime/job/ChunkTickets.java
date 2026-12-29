package com.storynpcs.runtime.job;

import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.IEventBus;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.stream.Collectors;

/**
 * The chunks that an NPC with the CHUNK_LOADER job keeps loaded. The tickets of a plugin are gone after a restart, so
 * here they are in the list of {@code /forceload}, and the world remembers which of them are there for which NPC.
 * What was on that list before is somebody else's and stays.
 */
public final class ChunkTickets {

    private static final NamespacedKey KEY = new NamespacedKey("storynpcs", "chunk_loaders");
    /** Whom each chunk is held for, saved as {@code chunk=npc,npc;chunk=npc}. */
    private static final Map<ServerLevel, Map<Long, Set<UUID>>> HELD = new WeakHashMap<>();

    private ChunkTickets() {}

    public static void register(IEventBus modEventBus) {}

    /** Nothing happens when it holds the chunk already. */
    static void hold(StoryNpcEntity npc, ServerLevel level, ChunkPos chunk) {
        Map<Long, Set<UUID>> held = heldIn(level);
        long key = chunk.toLong();
        // False when it is on the list already: for another NPC, or because an operator wants it.
        boolean isNew = level.setChunkForced(chunk.x, chunk.z, true);
        if (!isNew && !held.containsKey(key)) return;
        if (held.computeIfAbsent(key, one -> new HashSet<>()).add(npc.getUUID())) save(level, held);
    }

    /** Nothing happens when it does not hold the chunk. */
    public static void letGo(StoryNpcEntity npc, ServerLevel level, ChunkPos chunk) {
        Map<Long, Set<UUID>> held = heldIn(level);
        Set<UUID> npcs = held.get(chunk.toLong());
        if (npcs == null || !npcs.remove(npc.getUUID())) return;
        if (npcs.isEmpty()) {
            held.remove(chunk.toLong());
            level.setChunkForced(chunk.x, chunk.z, false);
        }
        save(level, held);
    }

    private static Map<Long, Set<UUID>> heldIn(ServerLevel level) {
        return HELD.computeIfAbsent(level, one -> {
            Map<Long, Set<UUID>> held = new HashMap<>();
            String saved = one.getWorld().getPersistentDataContainer().getOrDefault(KEY, PersistentDataType.STRING, "");
            for (String entry : saved.split(";")) {
                String[] parts = entry.split("=");
                if (parts.length != 2) continue;
                Set<UUID> npcs = new HashSet<>();
                for (String npc : parts[1].split(",")) npcs.add(UUID.fromString(npc));
                held.put(Long.parseLong(parts[0]), npcs);
            }
            return held;
        });
    }

    private static void save(ServerLevel level, Map<Long, Set<UUID>> held) {
        var data = level.getWorld().getPersistentDataContainer();
        if (held.isEmpty()) {
            data.remove(KEY);
            return;
        }
        data.set(KEY, PersistentDataType.STRING, held.entrySet().stream()
                .map(one -> one.getKey() + "=" + one.getValue().stream().map(UUID::toString).collect(Collectors.joining(",")))
                .collect(Collectors.joining(";")));
    }
}
