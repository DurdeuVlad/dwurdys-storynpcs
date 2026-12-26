package com.storynpcs.runtime;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.entity.SavedTags;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.StoryNpcsAccess;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * NPCs of an imported world on the way to their places. Each one waits until
 * somebody loads its part of the world, so an import never has to load a whole
 * map. It is saved together with the world: after a crash the NPC is either
 * there or still waiting.
 */
public final class ImportedNpcs extends SavedData {

    /**
     * @param oldUuid the entity it replaces, so that a second import does not place it twice
     * @param memory  what its scripts have saved, see {@link ScriptNpcs#DATA_KEY}
     */
    public record Waiting(UUID oldUuid, NamespacedId npc, double x, double y, double z, float yaw,
                          CompoundTag memory) {
        private long chunk() {
            return ChunkPos.pack((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
        }
    }

    private static final SavedDataType<ImportedNpcs> TYPE =
            WorldTags.type("imported_npcs", ImportedNpcs::load, ImportedNpcs::save);
    private static final int CHECK_EVERY_TICKS = 10;
    /** A town that comes into view at once is spread over a few seconds. */
    private static final int AT_ONCE = 25;

    /** Dimension to chunk to NPCs. */
    private final Map<String, Map<Long, List<Waiting>>> waiting = new LinkedHashMap<>();
    private final Set<UUID> seen = new HashSet<>();

    public static ImportedNpcs of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    /** Whether this NPC was brought over before, even if somebody removed it since. */
    public boolean knows(UUID oldUuid) {
        return seen.contains(oldUuid);
    }

    public boolean isEmpty() {
        return seen.isEmpty();
    }

    public int waitingCount() {
        return waiting.values().stream().flatMap(chunks -> chunks.values().stream()).mapToInt(List::size).sum();
    }

    /** @return false when it was brought over before */
    public boolean add(String dimension, Waiting npc) {
        if (!seen.add(npc.oldUuid())) return false;
        waiting.computeIfAbsent(dimension, d -> new LinkedHashMap<>())
                .computeIfAbsent(npc.chunk(), c -> new ArrayList<>()).add(npc);
        setDirty();
        return true;
    }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % CHECK_EVERY_TICKS != 0) return;
        ImportedNpcs npcs = of(server);
        if (npcs.waiting.isEmpty()) return;
        int left = AT_ONCE;
        for (ServerLevel level : server.getAllLevels()) {
            Map<Long, List<Waiting>> chunks = npcs.waiting.get(level.dimension().identifier().toString());
            if (chunks != null) left = npcs.place(level, chunks, left);
        }
        npcs.waiting.values().removeIf(Map::isEmpty);
    }

    private int place(ServerLevel level, Map<Long, List<Waiting>> chunks, int most) {
        int left = most;
        for (Iterator<Map.Entry<Long, List<Waiting>>> all = chunks.entrySet().iterator(); all.hasNext() && left > 0;) {
            var chunk = all.next();
            // An entity added before the saved ones arrive is not reliably saved with them.
            if (!level.hasChunk(ChunkPos.getX(chunk.getKey()), ChunkPos.getZ(chunk.getKey()))
                    || !level.areEntitiesLoaded(chunk.getKey())) {
                continue;
            }
            for (Iterator<Waiting> here = chunk.getValue().iterator(); here.hasNext() && left > 0; left--) {
                if (!place(level, here.next())) continue;
                here.remove();
                setDirty();
            }
            if (chunk.getValue().isEmpty()) all.remove();
        }
        return left;
    }

    /** Returns whether there is nothing more to do for it. */
    private static boolean place(ServerLevel level, Waiting npc) {
        UUID uuid = UUID.nameUUIDFromBytes(("storynpcs-import:" + npc.oldUuid()).getBytes(StandardCharsets.UTF_8));
        var mod = StoryNpcsAccess.mod(level);
        if (level.getEntity(uuid) != null || mod == null || mod.getRegistry().getNpc(npc.npc()).isEmpty()) return true;
        StoryNpcEntity entity = StoryNpcRegistry.STORY_NPC.get().create(level, EntitySpawnReason.LOAD);
        if (entity == null) return true;
        entity.setUUID(uuid);
        entity.snapTo(npc.x(), npc.y(), npc.z(), npc.yaw(), 0);
        entity.setYHeadRot(npc.yaw());
        entity.setYBodyRot(npc.yaw());
        entity.setDefinitionId(npc.npc().toString());
        entity.setStartPosition(entity.blockPosition());
        if (!npc.memory().isEmpty()) entity.getPersistentData().put(ScriptNpcs.DATA_KEY, npc.memory());
        return level.addFreshEntity(entity);
    }

    // ---- saving ----

    private static ImportedNpcs load(CompoundTag saved) {
        ImportedNpcs npcs = new ImportedNpcs();
        for (Tag uuid : saved.getListOrEmpty("seen")) {
            uuid.asIntArray().filter(ints -> ints.length == 4).map(UUIDUtil::uuidFromIntArray).ifPresent(npcs.seen::add);
        }
        for (Tag entry : saved.getListOrEmpty("waiting")) {
            CompoundTag npc = (CompoundTag) entry;
            Waiting one = new Waiting(SavedTags.uuid(npc, "old").orElseGet(UUID::randomUUID), NamespacedId.of(npc.getStringOr("npc", "")), npc.getDoubleOr("x", 0.0),
                    npc.getDoubleOr("y", 0.0), npc.getDoubleOr("z", 0.0), npc.getFloatOr("yaw", 0.0F),
                    npc.getCompoundOrEmpty("memory"));
            npcs.waiting.computeIfAbsent(npc.getStringOr("dimension", ""), d -> new LinkedHashMap<>())
                    .computeIfAbsent(one.chunk(), c -> new ArrayList<>()).add(one);
        }
        return npcs;
    }

    private CompoundTag save() {
        CompoundTag saved = new CompoundTag();
        ListTag old = new ListTag();
        seen.stream().sorted().forEach(uuid -> old.add(new net.minecraft.nbt.IntArrayTag(UUIDUtil.uuidToIntArray(uuid))));
        saved.put("seen", old);
        ListTag all = new ListTag();
        waiting.forEach((dimension, chunks) -> chunks.values().forEach(npcs -> npcs.forEach(npc -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("dimension", dimension);
            SavedTags.putUuid(entry, "old", npc.oldUuid());
            entry.putString("npc", npc.npc().toString());
            entry.putDouble("x", npc.x());
            entry.putDouble("y", npc.y());
            entry.putDouble("z", npc.z());
            entry.putFloat("yaw", npc.yaw());
            if (!npc.memory().isEmpty()) entry.put("memory", npc.memory());
            all.add(entry);
        })));
        saved.put("waiting", all);
        return saved;
    }
}
