package com.storynpcs.runtime.job;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.job.JobInstance;
import com.storynpcs.domain.job.JobType;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.runtime.NpcGestures;

/**
 * Bounded per-tick job handlers (P6-4). The entity's tick calls {@link #run}
 * only when the {@link JobInstance}'s own {@code tickPeriod} says the handler
 * is due; every handler mutates the world on the server thread with explicit
 * per-cycle bounds — no job can spawn unbounded entities, chunks, or tasks.
 */
public final class NpcJobRuntime {

    /**
     * GUARD: threat written for a sight-acquired hostile — the same magnitude
     * {@code NpcAttackOnSightGoal} uses so engagement and decay behave
     * identically regardless of which system acquired the target.
     */
    private static final int GUARD_SIGHT_THREAT = 200;
    /** GUARD: without a ranged attack, a phantom or ghast further up than this is left alone. */
    private static final double GUARD_MELEE_HEIGHT = 4.0;
    private static final int SPAWNER_MAX_OFFSET_TRIES = 8;
    /** Persistent-data key naming the SPAWNER-job NPC that created an entity. */
    public static final String JOB_SPAWNER_KEY = "JobSpawner";

    private NpcJobRuntime() {}

    /**
     * Runs one due job cycle for the entity. Unsupported job types fail closed:
     * they log once per entity and perform no mutations — a configured but
     * unsupported job is never silently mistaken for a working one.
     */
    public static void run(StoryNpcEntity npc, JobInstance job) {
        if (!(npc.level() instanceof ServerLevel level) || !npc.isAlive()) {
            return;
        }
        var config = job.getConfig();
        if (NpcWorker.isHandwork(job)) {
            var worker = npc.getWorker();
            if (worker == null && job.getBuilderSchematic() != null) {
                runBuilder(npc, level, job); // too large to be built by hand
            } else if (worker == null) {
                npc.retryWork(); // the schematic may turn up later
            } else if (!worker.canWalk()) {
                worker.workInPlace(level.getGameTime());
            }
            return; // otherwise NpcWorkGoal does it
        }
        switch (config.getType()) {
            case HEALER -> runHealer(npc, level, config.getEffectRadiusBlocks());
            case BARD -> runBard(npc, level, config.getEffectRadiusBlocks());
            case GUARD -> runGuard(npc, level, config.getEffectRadiusBlocks());
            case FARMER -> FarmerWork.growAround(level, npc.blockPosition(), config.getWorkRadiusBlocks());
            case CHUNK_LOADER -> runChunkLoader(npc, level, config.getChunkRadius());
            case SPAWNER -> runSpawner(npc, level, config);
            case CONVERSATION ->
                    npc.dispatchScriptHook(com.storynpcs.script.ScriptHook.TICK);
            case PUPPET -> runPuppet(npc, config);
            case ITEM_GIVER -> { /* interact-driven — handled in mobInteract */ }
            case BUILDER -> runBuilder(npc, level, job);
            case FOLLOWER -> { } // marks the NPC as hireable; NpcFollowFormationGoal does the walking
            default -> logUnsupportedOnce(npc, config.getType());
        }
    }

    /**
     * BUILDER job of an NPC that stands still ({@code walkToWork: false}; the
     * others are {@link NpcWorker}s): keep one in-flight tagged schematic build anchored at the
     * NPC — the target's maintain/rebuild semantics. The schematic resolves
     * once per RUNNING stint ({@link JobInstance#getBuilderSchematic}); while a
     * build with this NPC's tag is draining the cycle is a no-op, and when
     * {@code buildMaintain} is off the job submits exactly once.
     */
    private static void runBuilder(StoryNpcEntity npc, ServerLevel level, JobInstance job) {
        var config = job.getConfig();
        if (config.getBuildSchematicId() == null) {
            return;
        }
        var mod = StoryNpcsAccess.mod(level);
        if (mod == null) {
            return;
        }
        var buildService = mod.getSchematicBuildService();
        String tag = "job-builder:" + npc.getUUID();
        if (buildService.hasActiveBuild(tag)) {
            return; // previous plan still draining — bounded, nothing to do
        }
        if (job.getTicksRun() > 0 && !config.isBuildMaintain()
                && job.getBuilderSchematic() != null) {
            return; // single-shot build already submitted
        }
        var schematic = job.getBuilderSchematic();
        if (schematic == null) {
            // The store goes by file name; the id's namespace is not part of it.
            var loaded = com.storynpcs.domain.schematic.SchematicStore.load(
                    level.getServer(), config.getBuildSchematicId().getPath());
            if (loaded.schematic().isEmpty()) {
                if (npc.markUnsupportedJobLogged(JobType.BUILDER)) {
                    StoryNpcs.LOGGER.info("BUILDER job on actor {} cannot resolve schematic '{}': {}",
                            npc.getUUID(), config.getBuildSchematicId(), loaded.error());
                }
                return;
            }
            schematic = loaded.schematic().get();
            job.setBuilderSchematic(schematic);
        }
        var rejection = buildService.startBuild(
                level, schematic, npc.blockPosition(), 0, tag);
        rejection.ifPresent(msg -> {
            if (npc.markUnsupportedJobLogged(JobType.BUILDER)) {
                StoryNpcs.LOGGER.info("BUILDER job on actor {} rejected: {}",
                        npc.getUUID(), msg);
            }
        });
    }

    /**
     * PUPPET job: drive the synced emote lifecycle as the target's mannequin
     * animation loop. A {@code scriptId} that names an emote loops that single
     * animation; any other scriptId falls through to the scheduled script
     * path; an absent scriptId cycles the emote vocabulary deterministically.
     * Durations span two tick periods so the emote is still active when the
     * next cycle resolves the next index — every stint stays under
     * {@link com.storynpcs.domain.npc.NpcEmote#MAX_DURATION_TICKS}.
     */
    private static void runPuppet(StoryNpcEntity npc, com.storynpcs.domain.job.JobConfig config) {
        int duration = (int) Math.min(2L * config.getTickPeriod(),
                com.storynpcs.domain.npc.NpcEmote.MAX_DURATION_TICKS);
        var scriptId = config.getScriptId();
        if (scriptId != null) {
            com.storynpcs.domain.npc.NpcEmote emote = null;
            try {
                emote = com.storynpcs.domain.npc.NpcEmote.fromWire(scriptId.getPath());
            } catch (IllegalArgumentException notAnEmote) {
                // A scriptId that is not an emote name is a scheduler script.
            }
            if (emote != null && emote != com.storynpcs.domain.npc.NpcEmote.NONE) {
                if (npc.activeEmote() != emote) {
                    npc.playEmote(emote, duration);
                }
                return;
            }
            npc.dispatchScriptHook(com.storynpcs.script.ScriptHook.TICK);
            return;
        }
        var values = com.storynpcs.domain.npc.NpcEmote.values();
        // ordinal 0 is NONE — cycle 1..N-1 so the loop never rests in NONE.
        int next = npc.activeEmote().ordinal() % (values.length - 1) + 1;
        npc.playEmote(values[next], duration);
    }

    /** HEALER job: small periodic heal to players inside the effect radius. */
    private static void runHealer(StoryNpcEntity npc, ServerLevel level, double radius) {
        double r2 = radius * radius;
        var box = npc.getBoundingBox().inflate(radius);
        for (var player : level.getEntitiesOfClass(Player.class, box,
                p -> p.isAlive() && p.distanceToSqr(npc) <= r2
                        && p.getHealth() < p.getMaxHealth())) {
            player.heal(1.0f);
            NpcGestures.heal(npc, player);
        }
    }

    /** BARD job: brief regeneration pulse for players inside the effect radius. */
    private static void runBard(StoryNpcEntity npc, ServerLevel level, double radius) {
        double r2 = radius * radius;
        var box = npc.getBoundingBox().inflate(radius);
        var listeners = level.getEntitiesOfClass(Player.class, box,
                p -> p.isAlive() && p.distanceToSqr(npc) <= r2);
        for (var player : listeners) {
            player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 40, 0, true, true));
        }
        if (!listeners.isEmpty()) {
            NpcGestures.play(npc, listeners.get(0));
        }
    }

    /**
     * GUARD job: acquire the nearest hostile mob in range when the NPC is not
     * already fighting — engagement itself runs through the normal melee goal.
     * Goes by {@link Enemy}: slimes, magma cubes, phantoms, ghasts and hoglins
     * are no {@code Monster}s.
     * Acquisition feeds the canonical threat table ({@link
     * com.storynpcs.ai.combat.ThreatManager#addThreat}); writing only the
     * vanilla {@code Mob.target} field would be a dead write — no goal consumes
     * it.
     */
    public static void runGuard(StoryNpcEntity npc, ServerLevel level, double radius) {
        if (npc.getThreatManager().getCurrentTarget().isPresent()) {
            return;
        }
        double r2 = radius * radius;
        boolean shoots = npc.getDefinition().map(def -> def.getStats().getRanged().isEnabled()).orElse(false);
        Mob nearest = null;
        double nearestDist = Double.MAX_VALUE;
        for (var monster : level.getEntitiesOfClass(Mob.class,
                npc.getBoundingBox().inflate(radius),
                m -> m instanceof Enemy && m.isAlive() && m.distanceToSqr(npc) <= r2
                        && (shoots || Math.abs(m.getY() - npc.getY()) <= GUARD_MELEE_HEIGHT))) {
            double d = monster.distanceToSqr(npc);
            if (d < nearestDist) {
                nearest = monster;
                nearestDist = d;
            }
        }
        if (nearest != null) {
            npc.getThreatManager().addThreat(nearest.getUUID(), GUARD_SIGHT_THREAT);
        }
    }

    /**
     * CHUNK_LOADER: furthest a loader's wanted set can reach, in chunks — the
     * same value {@link #runChunkLoader} clamps {@code chunkRadius} to.
     */
    private static final int CHUNK_LOADER_MAX_RADIUS = 3;

    /**
     * CHUNK_LOADER job: keep chunks in a bounded radius force-loaded.
     * Forcing is re-asserted every cycle (bounded — at most (2*MAX+1)^2 calls)
     * so a shared chunk released by a departed or moved loader is healed on the
     * survivor's next cycle rather than left permanently un-forced.
     */
    private static void runChunkLoader(StoryNpcEntity npc, ServerLevel level, int chunkRadius) {
        int radius = Math.max(0, Math.min(chunkRadius, CHUNK_LOADER_MAX_RADIUS));
        var center = npc.chunkPosition();
        var wanted = new java.util.HashSet<ChunkPos>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                wanted.add(new ChunkPos(center.x() + dx, center.z() + dz));
            }
        }
        var forced = npc.jobForcedChunks();
        for (var pos : wanted) {
            forced.add(pos);
            level.setChunkForced(pos.x(), pos.z(), true);
        }
        var it = forced.iterator();
        while (it.hasNext()) {
            var pos = it.next();
            if (!wanted.contains(pos)) {
                releaseForcedChunk(npc, level, pos);
                it.remove();
            }
        }
    }

    /**
     * Un-forces a chunk only when no other loaded loader still claims it.
     * Another loader can only want this chunk from inside its own clamped
     * radius, so a scan spanning {@code MAX_RADIUS + 1} chunks around the
     * position covers every possible claimant — the check is bounded, not a
     * world-wide sweep.
     */
    public static void releaseForcedChunk(StoryNpcEntity owner, ServerLevel level, ChunkPos pos) {
        double scanBlocks = (CHUNK_LOADER_MAX_RADIUS + 2.0) * 16.0;
        var scanBox = new AABB(pos.getMiddleBlockPosition((int) owner.getY())).inflate(scanBlocks);
        for (var other : level.getEntitiesOfClass(StoryNpcEntity.class, scanBox,
                e -> e != owner && e.jobForcedChunks().contains(pos))) {
            return;
        }
        level.setChunkForced(pos.x(), pos.z(), false);
    }

    /**
     * SPAWNER job: spawn up to {@code spawnCount} NPC entities per cycle, never
     * exceeding {@code maxSpawnedAlive}. Ownership is stamped into each
     * spawned entity's persistent data.
     */
    private static void runSpawner(StoryNpcEntity npc, ServerLevel level,
                                   com.storynpcs.domain.job.JobConfig config) {
        if (config.getSpawnDefinitionId() == null) {
            return;
        }
        var mod = StoryNpcsAccess.mod(level);
        if (mod == null) {
            return;
        }
        var defOpt = mod.getRegistry().getNpc(config.getSpawnDefinitionId());
        if (defOpt.isEmpty()) {
            return;
        }
        double radius = Math.max(2.0, Math.min(config.getWorkRadiusBlocks(), 32.0));
        // Counted level-wide: spawned NPCs that wandered off still use a slot.
        int alive = 0;
        for (var e : level.getAllEntities()) {
            if (e instanceof StoryNpcEntity && e.isAlive()
                    && com.storynpcs.entity.SavedTags.uuid(e.getPersistentData(), JOB_SPAWNER_KEY)
                            .filter(npc.getUUID()::equals).isPresent()) {
                alive++;
            }
        }
        int toSpawn = Math.min(Math.max(1, config.getSpawnCount()),
                Math.max(0, config.getMaxSpawnedAlive() - alive));
        for (int i = 0; i < toSpawn; i++) {
            BlockPos pos = null;
            for (int attempt = 0; attempt < SPAWNER_MAX_OFFSET_TRIES; attempt++) {
                var candidate = npc.blockPosition().offset(
                        level.getRandom().nextInt((int) radius * 2 + 1) - (int) radius,
                        0,
                        level.getRandom().nextInt((int) radius * 2 + 1) - (int) radius);
                var ground = level.getHeightmapPos(
                        net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                        candidate);
                if (level.getWorldBorder().isWithinBounds(ground)
                        && !level.getBlockState(ground).isSolidRender()) {
                    pos = ground;
                    break;
                }
            }
            if (pos == null) {
                break;
            }
            var spawned = com.storynpcs.entity.StoryNpcRegistry.STORY_NPC.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            if (spawned == null) {
                break;
            }
            spawned.setDefinitionId(config.getSpawnDefinitionId().toString());
            spawned.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5,
                    level.getRandom().nextFloat() * 360.0f, 0.0f);
            com.storynpcs.entity.SavedTags.putUuid(spawned.getPersistentData(), JOB_SPAWNER_KEY, npc.getUUID());
            // Not saved with the chunk: the job refills them, so an unloaded
            // copy can never come back on top of its replacement.
            spawned.getPersistentData().putBoolean(StoryNpcEntity.TRANSIENT_KEY, true);
            level.addFreshEntity(spawned);
            NpcGestures.summon(npc, spawned);
        }
    }

    private static void logUnsupportedOnce(StoryNpcEntity npc, JobType type) {
        if (npc.markUnsupportedJobLogged(type)) {
            StoryNpcs.LOGGER.info(
                    "Job type {} on actor {} has no implemented handler - configured job is inert",
                    type, npc.getUUID());
        }
    }
}
