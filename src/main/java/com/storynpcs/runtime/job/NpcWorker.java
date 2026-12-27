package com.storynpcs.runtime.job;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.ai.NpcAuthoredBehaviorGoals;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.job.JobInstance;
import com.storynpcs.domain.job.JobType;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.domain.schematic.SchematicStore;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.sim.SimulationScheduler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * A builder, farmer or cook at work: walks to what needs doing, looks at it, swings
 * its tool and does it, then goes back to where it stood. Driven by
 * {@link com.storynpcs.ai.NpcWorkGoal}. While the NPC can't walk, because no
 * player is near or because it was hired, the job goes on without walking.
 *
 * <p>Work never depends on getting there: where no way leads to a place, the
 * NPC works from as near as it came.
 */
public final class NpcWorker {

    public static final String POST_KEY = "storynpcs:work_post";
    /** Larger buildings (about 40 blocks on each side) would take hours by hand and go up around the NPC instead. */
    public static final int MAX_VOLUME = 65_536;
    private static final double WALK_SPEED = 1.0;
    /** Ways tried to one place before the NPC works from where it stands. */
    private static final int MAX_WAYS = 3;
    /** Ticks between two looks at the block that the NPC walks to or works at. */
    private static final int LOOK_PERIOD = 5;
    /** Players see a mob of normal size up to 64 blocks away, and larger ones from farther. */
    private static final double SEEN_FROM = 64;
    /** The NPC is on its feet before somebody who comes closer sees it. */
    private static final double SEEN_MARGIN = 16;
    private static final int SEEN_PERIOD = 20;

    private final StoryNpcEntity npc;
    private final JobInstance job;
    private final NpcWork work;

    /** Where the NPC stood before it went to work, and which way it looked. */
    private BlockPos post;
    private float postYaw;

    /** The place the NPC walks to or works at, see {@link NpcWork#place}. */
    private Long place;
    private int ways;
    private boolean settled;
    private Way way;
    private long nextSwingAt;
    private long restFrom;

    private BlockPos target;
    private long lookAgainAt;
    private boolean seen;
    private long seenUntil;

    private NpcWorker(StoryNpcEntity npc, JobInstance job, ServerLevel level, @Nullable NpcWork work) {
        this.npc = npc;
        this.job = job;
        this.work = work != null ? work : job.getConfig().getType() == JobType.COOK
                ? new CookWork(npc, level, job.getConfig(), this::middleOfField)
                : new FarmerWork(npc, level, job.getConfig(), this::middleOfField);
        CompoundTag saved = npc.getPersistentData().getCompoundOrEmpty(POST_KEY);
        if (saved.contains("pos")) {
            BlockPos pos = BlockPos.of(saved.getLongOr("pos", 0));
            if (pos.closerToCenterThan(npc.position(), BuildSite.MOVED_AWAY)) {
                post = pos;
                postYaw = saved.getFloatOr("yaw", 0);
            } else {
                npc.getPersistentData().remove(POST_KEY);
            }
        }
    }

    /** Whether this job is done by hand, unless the owner switched that off. */
    public static boolean isHandwork(JobInstance job) {
        var config = job.getConfig();
        return config.isEnabled() && (config.getType() == JobType.COOK || config.isWalkToWork()
                && (config.getType() == JobType.FARMER || config.getType() == JobType.BUILDER));
    }

    /** @return {@code null} if the NPC can't do the work by hand, for example without its schematic */
    @Nullable
    public static NpcWorker start(StoryNpcEntity npc, JobInstance job) {
        if (!(npc.level() instanceof ServerLevel level) || !isHandwork(job)) {
            return null;
        }
        if (job.getConfig().getType() == JobType.FARMER || job.getConfig().getType() == JobType.COOK) {
            return new NpcWorker(npc, job, level, null);
        }
        var mod = StoryNpcsAccess.mod(level);
        if (mod == null) {
            return null;
        }
        var id = job.getConfig().getBuildSchematicId();
        if (id == null) {
            return new NpcWorker(npc, job, level, new OpenSiteWork(npc, level, job.getConfig()));
        }
        // The store goes by file name; the id's namespace is not part of it.
        var loaded = SchematicStore.load(level.getServer(), id.getPath());
        if (loaded.schematic().isEmpty()) {
            if (npc.markUnsupportedJobLogged(JobType.BUILDER)) {
                StoryNpcs.LOGGER.info("BUILDER job on actor {} cannot resolve schematic '{}': {}",
                        npc.getUUID(), id, loaded.error());
            }
            return null;
        }
        var schematic = loaded.schematic().get();
        if (schematic.blocks().length > MAX_VOLUME) {
            job.setBuilderSchematic(schematic); // see NpcJobRuntime.runBuilder
            return null;
        }
        return new NpcWorker(npc, job, level, new BuilderWork(npc, level, schematic,
                BuildSite.of(npc, id.getPath()), job.getConfig(), mod.getSchematicBuildService()));
    }

    /** Whether the NPC may go to its work, or has to do it from where it is. */
    public boolean canWalk() {
        return job.getConfig().isWalkToWork() && !npc.isNoAi() && !npc.isHired() && !npc.isPassenger()
                && npc.simulationCapabilityPeriod(SimulationScheduler.Capability.PATHING) >= 0
                && isSeen();
    }

    /** Walking is only worth its cost while somebody can see it. Looked up once a second. */
    private boolean isSeen() {
        long now = npc.level().getGameTime();
        if (now >= seenUntil) {
            seenUntil = now + SEEN_PERIOD;
            double from = SEEN_FROM * Math.max(1, npc.getBoundingBox().getSize()) + SEEN_MARGIN;
            seen = npc.level().players().stream().anyMatch(player -> player.distanceToSqr(npc) <= from * from);
        }
        return seen;
    }

    /** What the NPC works at. A look at the world for every one of hundreds of workers in every tick adds up. */
    @Nullable
    private BlockPos target(long now) {
        if (now >= lookAgainAt) {
            target = mayWork() ? work.next(now) : null;
            lookAgainAt = now + (target == null ? 1 : LOOK_PERIOD);
        }
        return target;
    }

    /** A server can turn building off; the builder then stands at its post. */
    private boolean mayWork() {
        return job.getConfig().getType() != JobType.BUILDER || ServerSettings.BUILD_ENABLED.get();
    }

    /** Fighting comes first, and so does going inside at night for those who do that. */
    private boolean isBusy() {
        return npc.getTarget() != null || npc.getThreatManager().getCurrentTarget().isPresent()
                || NpcAuthoredBehaviorGoals.wantsShelter(npc);
    }

    /** The job's own beat, for NPCs that can't walk to their work. */
    public void workInPlace(long now) {
        if (!isBusy() && mayWork()) {
            work.workInPlace(job.getConfig().getTickPeriod(), now);
        } else {
            work.pause();
        }
    }

    /** Whether there is work to walk to, or the way back from it is still ahead. */
    public boolean wantsToMove(long now) {
        return job.getState() == JobInstance.State.RUNNING && canWalk() && !isBusy()
                && (target(now) != null || post != null);
    }

    /** The NPC leaves what it was doing and goes to work. */
    public void begin() {
        place = null;
        if (post == null && standsAtPost()) {
            post = npc.blockPosition();
            postYaw = npc.getYRot();
            savePost();
        }
    }

    /** Only NPCs that stand somewhere go back there, the others have their own way around. */
    private boolean standsAtPost() {
        return npc.getDefinition().map(def -> def.getAi() == null
                || def.getAi().getMovementType() == NpcAi.MovementType.STANDING).orElse(true);
    }

    private void savePost() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("pos", post.asLong());
        tag.putFloat("yaw", postYaw);
        npc.getPersistentData().put(POST_KEY, tag);
    }

    /** The field lies around the post, or for an NPC that wanders, around its home as long as that is near. */
    private BlockPos middleOfField() {
        if (post != null) {
            return post;
        }
        if (!standsAtPost() && npc.getStartPosition() != null
                && npc.getStartPosition().closerToCenterThan(npc.position(),
                        job.getConfig().getWorkRadiusBlocks() + npc.getDefinition()
                                .map(def -> def.getAi() == null ? 0 : def.getAi().getWalkingRange()).orElse(0))) {
            return npc.getStartPosition();
        }
        return npc.blockPosition();
    }

    public void tick(long now) {
        BlockPos target = target(now);
        if (target == null) {
            goBack(now);
            return;
        }
        long at = work.place(target);
        if (place == null || place != at) {
            place = at;
            ways = 0;
            settled = false;
            way = null;
        }
        if (!settled && work.isInReach(target)) {
            npc.getNavigation().stop();
            settled = true;
            way = null;
        }
        if (!settled) {
            walk(target, now);
            return;
        }
        Vec3 middle = Vec3.atCenterOf(target);
        npc.getLookControl().setLookAt(middle.x, middle.y, middle.z, 30.0F, 80.0F);
        turnTo(middle);
        if (now >= nextSwingAt) {
            npc.swing(InteractionHand.MAIN_HAND);
            npc.playMoment(com.storynpcs.domain.animation.AnimationMoment.WORKING);
            nextSwingAt = now + work.work(target, now);
            lookAgainAt = now;
        }
    }

    /** Standing mobs turn only their head; somebody who works faces the work. */
    private void turnTo(Vec3 point) { turnTo(npc, point); }

    static void turnTo(StoryNpcEntity npc, Vec3 point) {
        double dx = point.x - npc.getX();
        double dz = point.z - npc.getZ();
        if (dx * dx + dz * dz > 0.25) {
            float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90.0F;
            npc.setYRot(net.minecraft.util.Mth.approachDegrees(npc.getYRot(), yaw, 20.0F));
            npc.yBodyRot = npc.getYRot();
        }
    }

    private void walk(BlockPos target, long now) {
        if (way == null) {
            List<BlockPos> stands = ways < MAX_WAYS ? work.standsFor(target) : List.of();
            if (ways >= stands.size()) {
                settled = true; // no way there: work from here
                return;
            }
            way = new Way(Vec3.atBottomCenterOf(stands.get(ways)), now);
        }
        if (way.follow(now)) {
            // The last step may end behind somebody, or in a gap of the wall: then try the next place.
            settled = way.arrived && (way.exact || work.isInReach(target));
            ways++;
            way = null;
        }
    }

    private void goBack(long now) {
        if (place != null) {
            place = null;
            ways = 0;
            way = null;
            restFrom = now + 10; // a moment to look at the finished work
        }
        if (post == null || now < restFrom) {
            return;
        }
        if (way == null) {
            way = new Way(Vec3.atBottomCenterOf(work.restingPlace(post)), now);
        }
        if (!way.follow(now)) {
            return;
        }
        if (!way.arrived && ++ways < MAX_WAYS) {
            way = null;
            restFrom = now + 20;
            return;
        }
        if (!way.arrived) {
            // Shut in by its own work, most likely.
            npc.teleportTo(way.to.x, way.to.y, way.to.z);
            if (npc.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.POOF, way.to.x, way.to.y + 1, way.to.z, 8, 0.3, 0.5, 0.3, 0.02);
            }
        }
        rest();
    }

    /** One walk to an exact spot. Paths may end up to two blocks early, so the last step is made without one. */
    private final class Way {
        private static final double ARRIVED = 0.35;
        private static final double LAST_STEP = 2.5;
        private static final int LAST_STEP_TICKS = 40;

        private final Vec3 to;
        private final long until;
        private boolean asked;
        private int lastStep;
        private boolean arrived;
        private boolean exact = true;

        private Way(Vec3 to, long now) {
            this.to = to;
            this.until = now + 100 + (long) (10 * to.distanceTo(npc.position()));
            npc.getNavigation().stop();
        }

        /** @return {@code true} at the end of the walk; {@link #arrived} says whether it led to the spot */
        private boolean follow(long now) {
            double dx = to.x - npc.getX();
            double dz = to.z - npc.getZ();
            double flat = dx * dx + dz * dz;
            boolean level = Math.abs(to.y - npc.getY()) < 1.5;
            if (level && flat <= ARRIVED * ARRIVED) {
                arrived = true;
            } else if (now >= until) {
                arrived = false;
            } else if (!asked) {
                // A full queue of path requests is no reason to give up.
                asked = npc.getNavigation().moveTo(to.x, to.y, to.z, WALK_SPEED);
                return false;
            } else if (!npc.getNavigation().isDone()) {
                return false;
            } else if (level && flat <= LAST_STEP * LAST_STEP) {
                npc.getMoveControl().setWantedPosition(to.x, to.y, to.z, WALK_SPEED);
                if (++lastStep <= LAST_STEP_TICKS) {
                    return false;
                }
                arrived = true; // somebody stands there
                exact = false;
            } else {
                arrived = false;
            }
            npc.getNavigation().stop();
            return true;
        }
    }

    private void rest() {
        post = null;
        ways = 0;
        way = null;
        npc.getPersistentData().remove(POST_KEY);
        npc.getNavigation().stop();
        npc.setYRot(postYaw);
        npc.yBodyRot = postYaw;
        npc.setYHeadRot(postYaw);
    }

    /** Something else needs the NPC now. It knows its post and comes back to the work. */
    public void pause() {
        npc.getNavigation().stop();
        place = null;
        ways = 0;
        way = null;
        settled = false;
        work.pause();
    }

    public void close() {
        work.close();
    }
}
