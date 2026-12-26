package com.storynpcs.runtime.spawner;

import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.api.event.NpcSpawnerLifecycleEvent;
import com.storynpcs.creator.template.SpawnerRule;
import com.storynpcs.creator.template.SpawnerRuntimeState;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.persistence.SpawnerRuntimeStore;
import com.storynpcs.service.StoryNpcsApplicationService;
import com.storynpcs.yaml.DefinitionRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Bounded template-spawner driver (P8-1): anchored {@link SpawnerRule}s are
 * evaluated on a staggered 20-tick cadence — never more than one spawn per
 * rule per interval, never above quota, never outside a loaded chunk.
 *
 * <p>Ownership is durable: every ledger mutation commits through
 * {@link SpawnerRuntimeStore} so a restart enforces quotas against the actors
 * a spawner actually owns (without it, restart would see zero owned entities
 * and over-spawn while prior actors still exist). Entities are bound to their
 * spawner via the {@code TemplateSpawner} persistent-data key; the
 * {@code EntityLeaveLevelEvent} path resolves deaths, unloads, and despawns.
 *
 * <p>Semantics:
 * <ul>
 *   <li>{@code cleanupOnChunkUnload=true} — an owned actor is never written
 *       to chunk data, so a chunk unload removes it and frees its slot; an
 *       owned actor still loaded while the spawner's own anchor chunk is
 *       unloaded is also discarded.</li>
 *   <li>{@code respawnOnDeath=false} — each confirmed death permanently
 *       consumes one quota slot.</li>
 *   <li>An owned entity whose chunk is unloaded still exists on disk and keeps
 *       its slot. Only when the chunk it was last seen in has been loaded for
 *       {@value #MISSING_GRACE_TICKS} ticks without it is the slot released.
 *       That chunk is written to the ledger whenever the world is saved and
 *       when the server stops, so it is also known after a restart or a crash.</li>
 *   <li>Spawn definitions are instantiated lazily once per rule under
 *       {@code storynpcs:spawned/<path>} via the canonical create path —
 *       clone-spawns share one definition instead of polluting the registry
 *       per spawn.</li>
 * </ul>
 */
public final class NpcSpawnerRuntime {

    private static final Logger LOGGER = LoggerFactory.getLogger(NpcSpawnerRuntime.class);

    /** Persistent-data key marking an entity as owned by a template spawner. */
    public static final String OWNER_KEY = "TemplateSpawner";

    private static final int EVAL_PERIOD_TICKS = 20;
    private static final long MISSING_GRACE_TICKS = 400;
    private static final int MAX_PLACEMENT_ATTEMPTS = 8;
    private static final int FLOOR_SEARCH_DOWN = 6;
    private static final int FLOOR_SEARCH_UP = 3;

    private final Supplier<DefinitionRegistry> registry;
    private final Supplier<StoryNpcsApplicationService> appService;
    private final EventPublisher events;
    private final Supplier<SpawnerRuntimeStore> store;
    /** In-memory state cache — durable store wins on first access. */
    private final Map<String, SpawnerRuntimeState> states = new LinkedHashMap<>();
    private int pruneCountdown;

    public NpcSpawnerRuntime(Supplier<DefinitionRegistry> registry,
                             Supplier<StoryNpcsApplicationService> appService,
                             EventPublisher events,
                             Supplier<SpawnerRuntimeStore> store) {
        this.registry = registry;
        this.appService = appService;
        this.events = events;
        this.store = store;
    }

    /** Per-tick driver — cheap no-op outside each rule's evaluation slot. */
    public void tick(MinecraftServer server) {
        var rules = registry.get().getAllSpawnerRules();
        long now = server.overworld().getGameTime();
        if (--pruneCountdown <= 0) {
            pruneCountdown = EVAL_PERIOD_TICKS * 10;
            pruneStates(rules);
        }
        for (var rule : rules) {
            if (!rule.isEnabled() || !rule.isAnchored()) {
                continue;
            }
            // Deterministic stagger: each rule evaluates once per period on its
            // own slot, so a dense spawner set never bursts in one tick.
            long stagger = Math.floorMod(rule.getId().toString().hashCode(), EVAL_PERIOD_TICKS);
            if (Math.floorMod(now - stagger, EVAL_PERIOD_TICKS) != 0) {
                continue;
            }
            ServerLevel level = levelFor(server, rule);
            if (level == null) {
                continue;
            }
            try {
                evaluate(rule, level, now);
            } catch (RuntimeException e) {
                LOGGER.warn("Spawner {} evaluation failed: {}", rule.getId(), e.getMessage());
            }
        }
    }

    /** Forgets cached ledgers — they belong to the world that was open. */
    public void clear() {
        states.clear();
        pruneCountdown = 0;
    }

    /** Entity-join hook: an owned actor coming back from disk reclaims its slot. */
    public void onEntityJoinLevel(
            net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()
                || !(event.getEntity() instanceof StoryNpcEntity npc)) {
            return;
        }
        String ownerId = npc.getPersistentData().getString(OWNER_KEY);
        if (ownerId.isEmpty() || store.get() == null) {
            return;
        }
        NamespacedId spawnerId;
        try {
            spawnerId = NamespacedId.of(ownerId);
        } catch (RuntimeException e) {
            return;
        }
        if (registry.get().getSpawnerRule(spawnerId).isEmpty()) {
            return;
        }
        var state = stateFor(spawnerId);
        String uuid = npc.getUUID().toString();
        boolean changed = state.getOwnedUuids().add(uuid);
        changed |= rememberChunk(state, npc);
        changed |= state.getMissingSince().remove(uuid) != null;
        if (changed) {
            save(state);
        }
    }

    /** The world was saved: the ledger must name the same places as the saved chunks. */
    public void onLevelSave(net.neoforged.neoforge.event.level.LevelEvent.Save event) {
        if (event.getLevel() instanceof ServerLevel level) {
            rememberChunks(level);
        }
    }

    /**
     * Call while the ledger store is still open. The chunks unload only after it
     * is closed, so the leave hook can't record where the NPCs are any more.
     */
    public void onServerStopping(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            rememberChunks(level);
        }
    }

    private void rememberChunks(ServerLevel level) {
        for (var state : states.values()) {
            var rule = registry.get().getSpawnerRule(NamespacedId.of(state.getSpawnerId())).orElse(null);
            if (rule == null || !level.dimension().location().toString().equals(rule.getDimension())) {
                continue;
            }
            boolean changed = false;
            for (String uuid : state.getOwnedUuids()) {
                try {
                    if (level.getEntity(UUID.fromString(uuid)) instanceof StoryNpcEntity npc) {
                        changed |= rememberChunk(state, npc);
                    }
                } catch (IllegalArgumentException e) {
                    // Not a UUID: the next evaluation drops it.
                }
            }
            if (changed) {
                save(state);
            }
        }
    }

    /** Notes the chunk of a loaded actor. One that is never saved has no place to come back from. */
    private static boolean rememberChunk(SpawnerRuntimeState state, StoryNpcEntity npc) {
        String uuid = npc.getUUID().toString();
        if (npc.getPersistentData().getBoolean(StoryNpcEntity.TRANSIENT_KEY)) {
            return state.getLastChunks().remove(uuid) != null;
        }
        Long chunk = npc.chunkPosition().toLong();
        return !chunk.equals(state.getLastChunks().put(uuid, chunk));
    }

    /**
     * Entity-leave hook: resolves the owned-actor ledger for deaths, chunk
     * unloads, and despawns. Deaths free a slot (or permanently consume it
     * under {@code respawnOnDeath=false}); an unload under the cleanup policy
     * frees it too, because such an actor is not saved with its chunk.
     */
    public void onEntityLeaveLevel(
            net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()
                || !(event.getEntity() instanceof StoryNpcEntity npc)) {
            return;
        }
        String ownerId = npc.getPersistentData().getString(OWNER_KEY);
        if (ownerId == null || ownerId.isEmpty()) {
            return;
        }
        NamespacedId spawnerId;
        try {
            spawnerId = NamespacedId.of(ownerId);
        } catch (RuntimeException e) {
            return;
        }
        var rule = registry.get().getSpawnerRule(spawnerId).orElse(null);
        var state = stateFor(spawnerId);
        String uuid = npc.getUUID().toString();
        if (!state.getOwnedUuids().contains(uuid)) {
            return;
        }
        Entity.RemovalReason reason = npc.getRemovalReason();
        if (reason == Entity.RemovalReason.KILLED) {
            state.release(uuid);
            if (rule == null || !rule.isRespawnOnDeath()) {
                state.setDeaths(state.getDeaths() + 1);
            }
            publish(spawnerId, npc.getUUID(), NpcSpawnerLifecycleEvent.Kind.RELEASED_DEATH);
        } else if (reason == null || reason == Entity.RemovalReason.UNLOADED_TO_CHUNK) {
            // A chunk that unloads hides its entities first: they leave the level
            // here with no reason set, and are only marked as unloaded afterwards.
            if (npc.getPersistentData().getBoolean(StoryNpcEntity.TRANSIENT_KEY)) {
                state.release(uuid);
                publish(spawnerId, npc.getUUID(),
                        NpcSpawnerLifecycleEvent.Kind.RELEASED_UNLOAD_CLEANUP);
            } else {
                // Kept: the actor is on disk and rebinds when its chunk loads.
                rememberChunk(state, npc);
            }
        } else {
            state.release(uuid);
            publish(spawnerId, npc.getUUID(), NpcSpawnerLifecycleEvent.Kind.RELEASED_DESPAWNED);
        }
        save(state);
    }

    private void evaluate(SpawnerRule rule, ServerLevel level, long now) {
        BlockPos anchor = new BlockPos(rule.getAnchorX(), rule.getAnchorY(), rule.getAnchorZ());
        var state = stateFor(rule.getId());
        boolean changed = reconcile(rule, state, level, now);

        if (!level.hasChunkAt(anchor)) {
            // Anchor chunk unloaded — no spawns. Under the cleanup policy any
            // owned actor still loaded in a neighbouring chunk despawns too;
            // actors whose own chunk unloaded were resolved by the leave hook.
            if (rule.isCleanupOnChunkUnload()) {
                changed |= discardLoadedOwned(rule.getId(), state, level);
            }
            if (changed) {
                save(state);
            }
            return;
        }

        int effectiveCap = rule.isRespawnOnDeath()
                ? rule.getQuota() : Math.max(0, rule.getQuota() - state.getDeaths());
        if (state.getOwnedUuids().size() >= effectiveCap
                || !rule.shouldSpawn(state.getOwnedUuids().size(), state.getLastSpawnTick(), now)) {
            if (changed) {
                save(state);
            }
            return;
        }

        NamespacedId definitionId = resolveSpawnDefinition(rule, state);
        if (definitionId == null) {
            if (changed) {
                save(state);
            }
            return;
        }
        BlockPos pos = findPlacement(level, anchor, rule);
        if (pos == null) {
            if (changed) {
                save(state);
            }
            return;
        }
        var spawned = com.storynpcs.entity.StoryNpcRegistry.STORY_NPC.get().create(level);
        if (spawned == null) {
            if (changed) {
                save(state);
            }
            return;
        }
        spawned.setDefinitionId(definitionId.toString());
        spawned.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5,
                level.random.nextFloat() * 360.0f, 0.0f);
        spawned.getPersistentData().putString(OWNER_KEY, rule.getId().toString());
        spawned.getPersistentData().putBoolean(
                StoryNpcEntity.TRANSIENT_KEY, rule.isCleanupOnChunkUnload());
        if (!level.addFreshEntity(spawned)) {
            LOGGER.warn("Spawner {} spawn rejected by the level", rule.getId());
            if (changed) {
                save(state);
            }
            return;
        }
        state.getOwnedUuids().add(spawned.getUUID().toString());
        state.setLastSpawnTick(now);
        changed = true;
        publish(rule.getId(), spawned.getUUID(), NpcSpawnerLifecycleEvent.Kind.SPAWNED);
        if (changed) {
            save(state);
        }
    }

    /**
     * Ledger reconciliation: living actors reconfirm; actors in unloaded chunks
     * keep their slot; actors missing from a loaded chunk accrue missing-time
     * and are released after the grace bound. Returns whether the state changed.
     */
    private boolean reconcile(SpawnerRule rule, SpawnerRuntimeState state,
                              ServerLevel level, long now) {
        boolean changed = false;
        for (Iterator<String> it = state.getOwnedUuids().iterator(); it.hasNext();) {
            String uuid = it.next();
            Entity entity;
            try {
                entity = level.getEntity(UUID.fromString(uuid));
            } catch (IllegalArgumentException e) {
                it.remove();
                changed = true;
                continue;
            }
            if (entity != null && !entity.isRemoved()) {
                // Follow live edits of the rule's unload policy.
                entity.getPersistentData().putBoolean(
                        StoryNpcEntity.TRANSIENT_KEY, rule.isCleanupOnChunkUnload());
                // Worlds moved from Minecraft 1.20.1 before 1.3.1 lost this mark.
                if (!entity.getPersistentData().contains(OWNER_KEY)) {
                    entity.getPersistentData().putString(OWNER_KEY, rule.getId().toString());
                }
                if (state.getMissingSince().remove(uuid) != null) {
                    changed = true;
                }
                continue;
            }
            if (entity != null) { // found but removed — slot frees immediately
                it.remove();
                state.release(uuid);
                changed = true;
                continue;
            }
            Long lastChunk = state.getLastChunks().get(uuid);
            long homeChunk = lastChunk != null ? lastChunk
                    : net.minecraft.world.level.ChunkPos.asLong(
                            rule.getAnchorX() >> 4, rule.getAnchorZ() >> 4);
            if (!level.areEntitiesLoaded(homeChunk)) {
                state.getMissingSince().remove(uuid);
                continue;
            }
            long since = state.getMissingSince().computeIfAbsent(uuid, k -> now);
            if (now - since > MISSING_GRACE_TICKS) {
                it.remove();
                state.release(uuid);
                publish(rule.getId(), UUID.fromString(uuid),
                        NpcSpawnerLifecycleEvent.Kind.RELEASED_MISSING_GRACE);
                changed = true;
            }
        }
        return changed;
    }

    /** Discards owned actors still loaded while the anchor chunk is not. */
    private boolean discardLoadedOwned(NamespacedId spawnerId,
                                       SpawnerRuntimeState state, ServerLevel level) {
        boolean changed = false;
        // Snapshot: discarding fires the leave hook, which edits the ledger.
        for (String uuid : java.util.List.copyOf(state.getOwnedUuids())) {
            Entity entity;
            try {
                entity = level.getEntity(UUID.fromString(uuid));
            } catch (IllegalArgumentException e) {
                continue;
            }
            if (entity != null) {
                entity.discard();
                state.release(uuid);
                changed = true;
            }
        }
        return changed;
    }

    /**
     * The NPC this rule spawns: its own copy of the template, made the first time
     * it is needed, or the NPC that the rule names. Null while there is neither;
     * the spawner stays inert rather than failing.
     */
    private NamespacedId resolveSpawnDefinition(SpawnerRule rule, SpawnerRuntimeState state) {
        NamespacedId found = com.storynpcs.runtime.orchestration.SpawnDefinitions.resolve(
                registry.get(), appService.get(), rule.getTemplateId(), spawnedIdFor(rule.getId()));
        if (found != null) {
            state.setInstantiatedDefinitionId(found.toString());
            return found;
        }
        // The template is gone, but what was made from it can still be spawned.
        String made = state.getInstantiatedDefinitionId();
        return made != null && registry.get().getNpc(NamespacedId.of(made)).isPresent()
                ? NamespacedId.of(made) : null;
    }

    /** Deterministic spawn-definition id — stable across restarts, collision-safe. */
    public static NamespacedId spawnedIdFor(NamespacedId spawnerId) {
        String path = spawnerId.getPath().replace('/', '_');
        String leaf = "storynpcs".equals(spawnerId.getNamespace())
                ? path : spawnerId.getNamespace() + "_" + path;
        return NamespacedId.of("storynpcs", "spawned/" + leaf);
    }

    /** Deterministic placement: anchor first, then seeded offsets inside the radius. */
    private BlockPos findPlacement(ServerLevel level, BlockPos anchor, SpawnerRule rule) {
        var random = net.minecraft.util.RandomSource.create(
                rule.getId().toString().hashCode() * 31L + level.getGameTime());
        int radius = (int) Math.ceil(rule.getPlacementRadiusBlocks());
        for (int attempt = 0; attempt < MAX_PLACEMENT_ATTEMPTS; attempt++) {
            BlockPos candidate = attempt == 0 ? anchor : anchor.offset(
                    random.nextInt(radius * 2 + 1) - radius,
                    0,
                    random.nextInt(radius * 2 + 1) - radius);
            var ground = floorNear(level, candidate);
            if (level.getWorldBorder().isWithinBounds(ground)
                    && !level.getBlockState(ground).isSolidRender(level, ground)) {
                return ground;
            }
        }
        return null;
    }

    /** A place to stand close to the anchor's height, so a spawner works in a cave or a house; else the surface. */
    private static BlockPos floorNear(ServerLevel level, BlockPos candidate) {
        for (int step = 0; step <= FLOOR_SEARCH_DOWN; step++) {
            if (canStand(level, candidate.below(step))) return candidate.below(step);
            if (step <= FLOOR_SEARCH_UP && canStand(level, candidate.above(step))) return candidate.above(step);
        }
        return level.getHeightmapPos(
                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, candidate);
    }

    private static boolean canStand(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP)
                && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                && level.getFluidState(pos).isEmpty();
    }

    private ServerLevel levelFor(MinecraftServer server, SpawnerRule rule) {
        ResourceLocation dim;
        try {
            dim = ResourceLocation.parse(rule.getDimension());
        } catch (RuntimeException e) {
            return null;
        }
        for (ServerLevel level : server.getAllLevels()) {
            if (level.dimension().location().equals(dim)) {
                return level;
            }
        }
        return null;
    }

    /**
     * Drops the cached and durable ledger for a spawner — used when the rule
     * itself is being replaced wholesale (canonical delete does the same via
     * the store) or by tests that must prove fresh-spawn behavior against a
     * world whose durable records persist across runs.
     */
    public void resetState(NamespacedId spawnerId) {
        states.remove(spawnerId.toString());
        var s = store.get();
        if (s != null) {
            try {
                s.delete(spawnerId);
            } catch (java.io.IOException e) {
                LOGGER.warn("Could not reset spawner state {}: {}", spawnerId, e.getMessage());
            }
        }
    }

    private SpawnerRuntimeState stateFor(NamespacedId spawnerId) {
        String key = spawnerId.toString();
        var cached = states.get(key);
        if (cached != null) {
            return cached;
        }
        SpawnerRuntimeState state = null;
        var s = store.get();
        if (s != null) {
            try {
                state = s.load(spawnerId).orElse(null);
            } catch (java.io.IOException e) {
                LOGGER.warn("Could not load spawner state {}: {}", key, e.getMessage());
            }
        }
        if (state == null) {
            state = new SpawnerRuntimeState(key);
        }
        states.put(key, state);
        return state;
    }

    /** Drops state records whose rule no longer exists — once per prune pass. */
    private void pruneStates(java.util.List<SpawnerRule> rules) {
        var live = new java.util.HashSet<String>();
        for (var rule : rules) {
            live.add(rule.getId().toString());
        }
        var s = store.get();
        java.util.Set<String> persisted = java.util.Set.of();
        if (s != null) {
            try {
                persisted = new java.util.HashSet<>(s.listIds());
            } catch (RuntimeException e) {
                LOGGER.warn("Could not list spawner states: {}", e.getMessage());
            }
        }
        var candidates = new java.util.HashSet<>(states.keySet());
        candidates.addAll(persisted);
        for (String key : candidates) {
            if (live.contains(key)) {
                continue;
            }
            states.remove(key);
            if (s != null) {
                try {
                    s.delete(NamespacedId.of(key));
                } catch (java.io.IOException e) {
                    LOGGER.warn("Could not delete stale spawner state {}: {}", key, e.getMessage());
                }
            }
            try {
                publish(NamespacedId.of(key), null, NpcSpawnerLifecycleEvent.Kind.STATE_PRUNED);
            } catch (RuntimeException ignored) {}
        }
    }

    private void save(SpawnerRuntimeState state) {
        var s = store.get();
        if (s == null) {
            return;
        }
        try {
            s.save(state);
        } catch (java.io.IOException e) {
            // Durable write lost — in-memory ledger still enforces quotas this
            // run; a restart may over-spawn until ownership re-reconciles.
            LOGGER.warn("Spawner state {} could not persist: {}", state.getSpawnerId(), e.getMessage());
        }
    }

    private void publish(NamespacedId spawnerId, UUID actorUuid,
                         NpcSpawnerLifecycleEvent.Kind kind) {
        var publisher = events;
        if (publisher != null) {
            publisher.publish(new NpcSpawnerLifecycleEvent(spawnerId, actorUuid, kind));
        }
    }
}
