package com.storynpcs.runtime.job;

import com.storynpcs.entity.SavedTags;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.job.JobConfig;
import com.storynpcs.domain.job.JobInstance;
import com.storynpcs.domain.level.LevelSource;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.runtime.Footway;
import com.storynpcs.runtime.NpcGestures;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * SPAWNER job: calls NPCs and mobs to the NPC's side, never more than
 * {@code maxSpawnedAlive} at once. The caller's id is stamped into each of them.
 */
public final class SummonerWork {

    private static final int PLACE_TRIES = 12;
    /** Looking for a way costs more than looking for ground. */
    private static final int WAY_LOOKS = 6;
    /** How far up and down from its own feet a summoner looks for ground. */
    private static final int MAX_STEP = 4;
    private static final int CALLED_THREAT = 200;
    /** A fight counts as over after this much peace, so that a short loss of sight ends nothing. */
    private static final int CALM_TICKS = 100;

    private SummonerWork() {}

    static void run(StoryNpcEntity npc, ServerLevel level, JobInstance job) {
        JobConfig config = job.getConfig();
        LivingEntity target = npc.getThreatManager().getCurrentTarget()
                .map(level::getEntity).filter(LivingEntity.class::isInstance).map(LivingEntity.class::cast).orElse(null);
        long now = level.getGameTime();
        if (target != null) {
            job.setLastFightTick(now);
        } else if (config.getSpawnWhen() == JobConfig.SpawnWhen.FIGHTING) {
            if (config.isSpawnsLeave() && job.hasCalled() && now - job.getLastFightTick() >= CALM_TICKS) {
                dismiss(npc, level);
                job.setCalled(false);
            }
            return;
        }
        List<Mob> called = calledBy(npc, level);
        if (target != null) {
            called.forEach(mob -> sendAt(mob, target));
        }
        List<Caller> kinds = kinds(npc, level, config);
        int wanted = Math.min(config.getSpawnCount(), config.getMaxSpawnedAlive() - called.size());
        for (int i = 0; i < wanted && !kinds.isEmpty(); i++) {
            int turn = config.getSpawnOrder() == JobConfig.SpawnOrder.RANDOM
                    ? npc.getRandom().nextInt(kinds.size()) : job.nextTurn(kinds.size());
            if (call(npc, level, kinds.get(turn), config.getWorkRadiusBlocks(), target, false) != null) job.setCalled(true);
        }
    }

    /** One of a kind comes to the NPC's side, or null when there is no room for it. */
    private static @Nullable Mob call(StoryNpcEntity npc, ServerLevel level, Caller kind, double radius,
                                      @Nullable LivingEntity target, boolean withItsLevel) {
        Mob mob = kind.create();
        BlockPos place = mob == null ? null : findPlace(level, npc.blockPosition(), mob, 0, radius);
        if (place == null) return null;
        mob.snapTo(place.getX() + 0.5, place.getY(), place.getZ() + 0.5, npc.getRandom().nextFloat() * 360.0F, 0.0F);
        if (mob instanceof StoryNpcEntity helper) {
            var levels = helper.getDefinition().map(NpcDefinition::getLevel).orElse(null);
            if (levels == null ? withItsLevel : levels.getFrom() == LevelSource.CALLER) helper.takeLevelOf(npc);
        }
        enter(mob, level, place, npc.getUUID());
        NpcGestures.summon(npc, mob);
        if (target != null) sendAt(mob, target);
        return mob;
    }

    /**
     * Calls helpers without a job, for a boss. NPCs without a level of their own get that of the boss.
     *
     * @param id an NPC of this server, or a kind of mob
     */
    public static List<Mob> callHelpers(StoryNpcEntity npc, ServerLevel level, NamespacedId id, int count,
                                        double radius, @Nullable LivingEntity target) {
        List<Caller> kinds = new ArrayList<>();
        addNpc(kinds, level, id);
        if (kinds.isEmpty()) addMob(kinds, level, id);
        List<Mob> came = new ArrayList<>();
        for (int i = 0; i < count && !kinds.isEmpty(); i++) {
            Mob mob = call(npc, level, kinds.get(0), radius, target, true);
            if (mob != null) came.add(mob);
        }
        return came;
    }

    /**
     * One enemy comes to a place, for something that is no NPC. A mob that is read back from disk
     * later is a leftover, see {@link #isLeftover}, and an NPC is never written there.
     *
     * @param id    an NPC of this server, or a kind of mob
     * @param owner stamped into it, as for a summoner
     * @param near  no closer than this many blocks
     * @return null when there is no such thing or no room for it
     */
    public static @Nullable Mob callTo(ServerLevel level, BlockPos middle, NamespacedId id, UUID owner,
                                       double near, double far) {
        List<Caller> kinds = new ArrayList<>();
        addNpc(kinds, level, id);
        if (kinds.isEmpty()) addMob(kinds, level, id);
        Mob mob = kinds.isEmpty() ? null : kinds.getFirst().create();
        BlockPos place = mob == null ? null : findPlace(level, middle, mob, near, far);
        if (place == null) return null;
        mob.snapTo(place.getX() + 0.5, place.getY(), place.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
        enter(mob, level, place, owner);
        return mob;
    }

    private static void enter(Mob mob, ServerLevel level, BlockPos place, UUID owner) {
        SavedTags.putUuid(mob.getPersistentData(), NpcJobRuntime.JOB_SPAWNER_KEY, owner);
        if (mob instanceof StoryNpcEntity) {
            // Not saved with the chunk: an unloaded copy can never come back on top of its replacement.
            mob.getPersistentData().putBoolean(StoryNpcEntity.TRANSIENT_KEY, true);
        } else {
            net.neoforged.neoforge.event.EventHooks.finalizeMobSpawn(
                    mob, level, level.getCurrentDifficultyAt(place), EntitySpawnReason.MOB_SUMMONED, null);
        }
        level.addFreshEntityWithPassengers(mob);
    }

    /** Whoever this NPC called disappears, when it is set up that way. For the end of the NPC itself. */
    public static void dismissWhenDone(StoryNpcEntity npc, @Nullable JobInstance job) {
        if (job != null && job.getConfig().isSpawnsLeave()
                && job.getConfig().getSpawnWhen() == JobConfig.SpawnWhen.FIGHTING
                && job.hasCalled() && npc.level() instanceof ServerLevel level) {
            dismiss(npc, level);
            job.setCalled(false);
        }
    }

    /**
     * A called mob read back from disk: its summoner has called another one since, so it must
     * not come back. NPCs are never written to disk in the first place, except hired ones, who stay.
     */
    public static boolean isLeftover(net.minecraft.world.entity.Entity entity) {
        return isCalled(entity) && !(entity instanceof StoryNpcEntity);
    }

    /** Came because somebody called it, and no player has taken it over. */
    public static boolean isCalled(net.minecraft.world.entity.Entity entity) {
        return entity instanceof Mob mob && !belongsToPlayer(mob)
                && SavedTags.uuid(mob.getPersistentData(), NpcJobRuntime.JOB_SPAWNER_KEY).isPresent();
    }

    /** Hired, tamed or named: a player has taken it over, so it stays. */
    public static boolean belongsToPlayer(Mob mob) {
        if (mob instanceof StoryNpcEntity npc) return npc.isHired();
        return mob.hasCustomName() || mob instanceof OwnableEntity pet && pet.getOwnerReference() != null;
    }

    private static void dismiss(StoryNpcEntity npc, ServerLevel level) {
        for (Mob mob : calledBy(npc, level)) sendAway(mob, level);
    }

    /** It disappears, unless a player has taken it over. */
    public static void sendAway(Mob mob, ServerLevel level) {
        if (belongsToPlayer(mob)) return;
        level.sendParticles(ParticleTypes.POOF, mob.getX(), mob.getY(0.5), mob.getZ(), 12, 0.3, 0.5, 0.3, 0.02);
        mob.discard();
    }

    /** Counted in the whole level: those that wandered off still use a place. */
    private static List<Mob> calledBy(StoryNpcEntity npc, ServerLevel level) {
        List<Mob> called = new ArrayList<>();
        for (var entity : level.getAllEntities()) {
            if (entity instanceof Mob mob && mob.isAlive()
                    && SavedTags.uuid(mob.getPersistentData(), NpcJobRuntime.JOB_SPAWNER_KEY).filter(npc.getUUID()::equals).isPresent()) {
                called.add(mob);
            }
        }
        return called;
    }

    /** Fights this target, unless it has another one already. */
    public static void sendAt(Mob mob, LivingEntity target) {
        if (mob == target) return;
        if (mob instanceof StoryNpcEntity npc) {
            if (npc.getThreatManager().getCurrentTarget().isEmpty()) {
                npc.getThreatManager().addThreat(target.getUUID(), CALLED_THREAT);
            }
        } else if (mob.getTarget() == null || !mob.getTarget().isAlive()) {
            mob.setTarget(target);
        }
    }

    /** Makes one of the kinds on the list. */
    private interface Caller { @Nullable Mob create(); }

    /** What can be called here and now: only NPCs and mobs that exist, and no monsters on Peaceful. */
    private static List<Caller> kinds(StoryNpcEntity npc, ServerLevel level, JobConfig config) {
        List<Caller> kinds = new ArrayList<>();
        for (NamespacedId id : config.effectiveSpawns()) addNpc(kinds, level, id);
        for (NamespacedId id : config.getSpawnMobs()) addMob(kinds, level, id);
        return kinds;
    }

    private static void addNpc(List<Caller> kinds, ServerLevel level, NamespacedId id) {
        var mod = StoryNpcsAccess.mod(level);
        if (mod == null || mod.getRegistry().getNpc(id).isEmpty()) return;
        kinds.add(() -> {
            var called = StoryNpcRegistry.STORY_NPC.get().create(level, EntitySpawnReason.MOB_SUMMONED);
            if (called != null) called.setDefinitionId(id.toString());
            return called;
        });
    }

    private static void addMob(List<Caller> kinds, ServerLevel level, NamespacedId id) {
        BuiltInRegistries.ENTITY_TYPE
                .getOptional(Identifier.fromNamespaceAndPath(id.getNamespace(), id.getPath()))
                .filter(type -> type != StoryNpcRegistry.STORY_NPC.get()
                        && (level.getDifficulty() != Difficulty.PEACEFUL || type.getCategory().isFriendly()))
                // The dragon needs its own fight around it, and a boat fights nobody.
                .ifPresent(type -> kinds.add(() ->
                        type.create(level, EntitySpawnReason.MOB_SUMMONED) instanceof Mob mob && !(mob instanceof EnderDragon) ? mob : null));
    }

    /**
     * Ground near the height of the middle from which a way leads to it, so that a boss in a cellar is not helped
     * by mobs on the roof, and nobody has to look for the last enemy on a town wall. Without such a place it is
     * the one closest to that height; under the open sky the top of the next hill will do as well.
     */
    public static @Nullable BlockPos findPlace(ServerLevel level, BlockPos middle, Mob mob, double near, double far) {
        int radius = (int) Math.clamp(far, 2.0, 32.0);
        RandomSource random = level.getRandom();
        BlockPos best = null;
        int looks = 0;
        for (int attempt = 0; attempt < PLACE_TRIES; attempt++) {
            BlockPos column = middle.offset(random.nextInt(radius * 2 + 1) - radius, 0,
                    random.nextInt(radius * 2 + 1) - radius);
            if (column.distSqr(middle) < near * near) continue;
            if (!level.isLoaded(column) || !level.getWorldBorder().isWithinBounds(column)) continue;
            BlockPos place = groundIn(level, column, middle, mob);
            if (place == null) continue;
            if (looks < WAY_LOOKS && Math.abs(place.getY() - middle.getY()) <= far) {
                looks++;
                if (Footway.leads(mob, place, middle)) return place;
            }
            if (best == null || Math.abs(place.getY() - middle.getY()) < Math.abs(best.getY() - middle.getY())) best = place;
        }
        return best;
    }

    private static @Nullable BlockPos groundIn(ServerLevel level, BlockPos column, BlockPos middle, Mob mob) {
        for (int step = 0; step <= MAX_STEP; step++) {
            if (fits(level, mob, column.above(step))) return column.above(step);
            if (fits(level, mob, column.below(step))) return column.below(step);
        }
        if (!level.canSeeSky(middle)) return null;
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
        return fits(level, mob, top) ? top : null;
    }

    private static boolean fits(ServerLevel level, Mob mob, BlockPos pos) {
        boolean swims = mob.getNavigation() instanceof WaterBoundPathNavigation;
        var ground = level.getBlockState(pos.below());
        if (swims ? !level.getFluidState(pos).is(FluidTags.WATER)
                : !ground.isFaceSturdy(level, pos.below(), Direction.UP) || !level.getFluidState(pos).isEmpty()) {
            return false;
        }
        return level.noCollision(mob, mob.getDimensions(mob.getPose())
                .makeBoundingBox(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5));
    }
}
