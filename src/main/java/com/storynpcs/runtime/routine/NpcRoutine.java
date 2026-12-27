package com.storynpcs.runtime.routine;

import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.ai.NpcAuthoredBehaviorGoals;
import com.storynpcs.ai.NpcErrandGoal;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.ai.WaypointPath;
import com.storynpcs.domain.job.JobInstance;
import com.storynpcs.domain.job.JobType;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.routine.Activity;
import com.storynpcs.domain.routine.GameClock;
import com.storynpcs.domain.routine.Routine;
import com.storynpcs.domain.routine.RoutinePlace;
import com.storynpcs.domain.routine.RoutineStep;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.runtime.job.NpcWorker;
import com.storynpcs.sim.SimulationScheduler;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.OptionalLong;
import java.util.function.Predicate;

/**
 * The day of one NPC: chooses the step of its {@link Routine} by the clock of the game, brings the NPC
 * there and keeps it there. How it looks and moves meanwhile is up to
 * {@link RoutineStep#playedBy}; the walking to {@link NpcErrandGoal}.
 *
 * <p>Whoever is hired, plays in a scene or was sent off by a script lives by that instead. A talk and a
 * fight come first, and the day goes on after them.
 */
public final class NpcRoutine {

    /** Where it stood before its first step. The prefix keeps it when a world moves to another version of the game. */
    private static final String HOME_KEY = "storynpcs:routine_home";
    private static final int LOOK_PERIOD = 20;
    /** Awake after a fright, before it lies down again. */
    private static final int WIDE_AWAKE = 400;
    private static final int CALM_DOWN = 60;
    /** Ways that lead nowhere, then it appears there. */
    private static final int MAX_WAYS = 3;
    private static final int RETRY = 40;
    /** How often whoever sits on the ground looks for a chair again. */
    private static final int LOOK_FOR_SEAT = 300;
    private static final double AT_SPOT = 0.6;
    private static final double BESIDE = 1.3;
    /** Whoever was brought farther away than this has left its place. */
    private static final double AWAY = 3;
    /** Out of nowhere in front of somebody looks bad; from around a corner does not. */
    private static final int CORNER_NEAR = 18;
    private static final int CORNER_FAR = 34;
    private static final int CORNER_TRIES = 24;

    private final StoryNpcEntity npc;
    private final NpcErrandGoal walk;

    private boolean hasLooked;
    private RoutineStep step;
    private boolean settled;
    /** Where it stays in this part of the day; without a step, where it goes back to after its routine was taken away. */
    private @Nullable RestingPlace spot;
    private int ways;
    private long pauseUntil;
    private long nextLookForSeat;

    public NpcRoutine(StoryNpcEntity npc) {
        this.npc = npc;
        this.walk = new NpcErrandGoal(npc);
    }

    /** The goal that walks from one place of the day to the next. */
    public NpcErrandGoal walk() { return walk; }

    // ---- what the others ask ----

    /** The part of its day that counts now, or null. */
    public @Nullable RoutineStep step() { return step; }

    public boolean isSettled() { return settled; }

    /** Whether it sits or lies, so that nobody pushes it off. */
    public boolean isResting() { return settled && step != null && step.getActivity().rests(); }

    public boolean isAsleep() { return settled && step != null && step.getActivity() == Activity.SLEEP; }

    /** Where it belongs now; null for where it was set down. */
    public @Nullable BlockPos place() { return step == null || spot == null ? null : BlockPos.containing(spot.at()); }

    boolean hasSpotAt(BlockPos pos) { return spot != null && pos.equals(spot.pos()); }

    /** Builders, farmers and cooks work only while they are at work; everybody else rests only while asleep. */
    public boolean mayWork(JobInstance job) {
        if (step == null || job.getConfig().getType() == JobType.CHUNK_LOADER) return true;
        boolean byHand = job.getConfig().getType() == JobType.FARMER || job.getConfig().getType() == JobType.BUILDER
                || job.getConfig().getType() == JobType.COOK;
        return byHand ? step.getActivity() == Activity.WORK && settled : !isAsleep();
    }

    // ---- players ----

    /** Answers a click while it does not talk, for example in its sleep. @return false when it does talk */
    public boolean refusesTalk(ServerPlayer player) {
        if (step == null || step.talks() || !settled && step.getActivity() == Activity.SLEEP) return false;
        answer(player, step.getActivity() == Activity.SLEEP ? "asleep" : "silent", RoutineStep::talks);
        return true;
    }

    /** Whether its shop and other services are closed now. */
    public boolean isClosed() { return step != null && !step.offersServices(); }

    /** Answers somebody who wants to buy, travel and the like out of hours. */
    public void sayClosed(ServerPlayer player) { answer(player, "closed", RoutineStep::offersServices); }

    private void answer(ServerPlayer player, String key, Predicate<RoutineStep> over) {
        if (step.getRefusal() != null && !step.getRefusal().isBlank()) {
            npc.getSpeaker().tell(player, step.getRefusal().replace("@player", player.getName().getString())
                    .replace("@npc", npc.getName().getString()));
            return;
        }
        Routine routine = routine();
        OptionalLong until = routine == null ? OptionalLong.empty()
                : routine.next(npc.level().getOverworldClockTime(), npc.level().isRaining(), over);
        String text = "message.storynpcs.routine." + key;
        player.sendSystemMessage(until.isPresent() ? PlayerText.of(text + "_until", npc.getName(), GameClock.show(until.getAsLong()))
                : PlayerText.of(text, npc.getName()), true);
    }

    // ---- the day ----

    /** In every tick on the server. */
    public void tick(long now) {
        if (hasLooked && (now + npc.getId()) % LOOK_PERIOD != 0) return;
        hasLooked = true; // at once after it was loaded, or everybody would stand beside their beds for a second
        Routine routine = routine();
        if (routine == null && step == null && spot == null && !npc.getPersistentData().contains(HOME_KEY)) return;
        if (npc.isHired() || isElsewhere()) {
            stop();
            return;
        }
        if (routine == null) {
            goHome(now);
            return;
        }
        if (isFighting()) {
            pauseUntil = now + (step != null && step.getActivity() == Activity.SLEEP ? WIDE_AWAKE : CALM_DOWN);
            getUp();
            return;
        }
        if (npc.isTalking()) return;
        if (npc.getErrand().isPending()) {
            // A script or a scene has sent it off, and wants to see it there for a moment.
            pauseUntil = now + WIDE_AWAKE;
            getUp();
            return;
        }
        RoutineStep due = routine.stepAt(npc.level().getOverworldClockTime() - delay(), npc.level().isRaining());
        if (due == null) { // for example a routine for rain alone, and the sun shines
            goHome(now);
            return;
        }
        if (step == null && spot != null) stop(); // it was on its way home
        if (due != step) begin(due);
        if (step == null || !settled && now < pauseUntil) return;
        if (step.movement(plain()) == NpcAi.MovementType.PATHING) {
            if (!settled) joinPath();
        } else if (settled) stay(now);
        else go();
    }

    /** The routine that counts for this NPC; null when it has none, or when the server has turned them off. */
    private @Nullable Routine routine() {
        if (!ServerSettings.ROUTINES_ENABLED.get()) return null;
        NpcDefinition npc = plain();
        return npc == null || npc.getRoutine() == null || !npc.getRoutine().isUsed() ? null : npc.getRoutine();
    }

    /** The NPC as in its file, whatever the time is. */
    private @Nullable NpcDefinition plain() {
        var mod = StoryNpcsAccess.mod(npc);
        return mod == null ? null : npc.getState().resolveWrittenDefinition(mod.getRegistry()).orElse(null);
    }

    /** Lives by something else now: a scene, a quest, an event or whoever it follows. */
    private boolean isElsewhere() {
        var part = npc.getState().getPart();
        var mod = StoryNpcsAccess.mod(npc);
        return part != null && (part.home() != null || part.hasPose()) || npc.getQuestPart() != null || npc.isNoAi()
                || npc.isPassenger() || npc.isHiddenDefeat() || npc.getPersistentData().getBooleanOr(StoryNpcEntity.TRANSIENT_KEY, false)
                || mod != null && mod.getLinkedNpcRuntime().links().containsKey(npc.getUUID());
    }

    private boolean isFighting() {
        return npc.getTarget() != null || npc.getThreatManager().getCurrentTarget().isPresent() || npc.bossBattle().isRunning();
    }

    /**
     * A few minutes of the game, always the same for one NPC, so that a village does not get up in one tick. None
     * while the clock stands still: with it they would wait forever for the minute at which they set out.
     */
    private int delay() {
        if (npc.level() instanceof ServerLevel level && !level.getGameRules().get(GameRules.ADVANCE_TIME)) return 0;
        int most = GameClock.ticks(ServerSettings.ROUTINES_SPREAD_MINUTES.get().intValue());
        return most == 0 ? 0 : Math.floorMod(npc.getUUID().hashCode(), most + 1);
    }

    private void begin(RoutineStep next) {
        // After a change of the file the same part of the day comes again as another object.
        boolean goesOn = step != null && step.getAt().equals(next.getAt()) && step.getActivity() == next.getActivity();
        boolean isFirst = step == null;
        if (step == null && !npc.getPersistentData().contains(HOME_KEY)) rememberHome();
        getUp();
        walk.forget();
        leaveSpot();
        if (!isFirst && !goesOn || next.getActivity() != Activity.WORK) {
            npc.getPersistentData().remove(NpcWorker.POST_KEY);
        }
        if (npc.isSleeping() && next.getActivity() != Activity.SLEEP) npc.stopSleeping(); // loaded in the morning
        npc.forgetFightPost();
        step = next;
        ways = 0;
        if (!goesOn) pauseUntil = 0;
        show();
        if (!goesOn && !isFirst && step.getSay() != null && !step.getSay().isBlank()) {
            npc.getSpeaker().announce(step.getSay().replace("@npc", npc.getName().getString()));
        }
    }

    private void show() {
        npc.getState().setRoutine(step, settled);
        npc.refreshRoutine();
    }

    /** Begins this part of the day anew, for example after it was defeated and came back. */
    public void interrupt() { stop(); }

    /** Lives by its file alone from now on, from wherever it is. */
    private void stop() {
        if (step == null && spot == null) return;
        getUp();
        walk.forget();
        leaveSpot();
        ways = 0;
        if (step == null) return;
        step = null;
        show();
    }

    /** Nothing of its routine counts now: back to where it stood before that. */
    private void goHome(long now) {
        if (step != null) stop();
        CompoundTag home = npc.getPersistentData().getCompoundOrEmpty(HOME_KEY);
        boolean stands = npc.getDefinition().map(NpcDefinition::getAi)
                .filter(ai -> ai.getMovementType() != NpcAi.MovementType.STANDING).isEmpty();
        if (home.isEmpty() || !stands || npc.isSleeping()) {
            if (npc.isSleeping()) npc.stopSleeping();
            if (!stands) npc.getPersistentData().remove(HOME_KEY);
            return;
        }
        if (isFighting() || npc.isTalking() || npc.getErrand().isPending()) return;
        if (spot == null) spot = home();
        if (settled) {
            settled = false;
            spot = null;
            npc.getPersistentData().remove(HOME_KEY);
        } else {
            go();
        }
    }

    // ---- its places ----

    /** Whoever moves the home of an NPC with a routine means the place for the parts of the day that name none. */
    public void forgetHome() {
        npc.getPersistentData().remove(HOME_KEY);
        if (step != null && step.getPlace() == null) begin(step);
    }

    private void rememberHome() {
        BlockPos start = npc.homePosition();
        NpcDefinition npc = plain();
        boolean stands = npc == null || npc.getAi() == null || npc.getAi().getMovementType() == NpcAi.MovementType.STANDING;
        // Someone who stands may have been moved a bit since, and somebody who strolls is anywhere.
        Vec3 at = start == null || stands && start.closerToCenterThan(this.npc.position(), 64)
                ? this.npc.position() : Vec3.atBottomCenterOf(start);
        CompoundTag tag = new CompoundTag();
        tag.putDouble("x", at.x);
        tag.putDouble("y", at.y);
        tag.putDouble("z", at.z);
        tag.putFloat("yaw", this.npc.yBodyRot);
        this.npc.getPersistentData().put(HOME_KEY, tag);
    }

    private RestingPlace home() {
        if (!npc.getPersistentData().contains(HOME_KEY)) rememberHome();
        CompoundTag tag = npc.getPersistentData().getCompoundOrEmpty(HOME_KEY);
        return new RestingPlace(new Vec3(tag.getDoubleOr("x", 0), tag.getDoubleOr("y", 0), tag.getDoubleOr("z", 0)), tag.getFloatOr("yaw", 0), null);
    }

    /** The place of the step, before a seat or a bed is looked for. */
    private RestingPlace wanted() {
        RestingPlace home = home();
        RoutinePlace place = step.getPlace();
        if (place == null) return home;
        Vec3 at = new Vec3(place.x(), place.y(), place.z());
        // A copy of the NPC in another part of the world has no business there.
        if (!at.closerThan(home.at(), RoutinePlace.MAX_DISTANCE)) return home;
        return new RestingPlace(at, place.yaw() == null ? npc.getYRot() : place.yaw(), null);
    }

    private void leaveSpot() {
        var mod = StoryNpcsAccess.mod(npc);
        if (mod != null && spot != null) mod.getRoutines().giveBack(npc, spot.pos());
        spot = null;
    }

    private boolean findSpot(ServerLevel level) {
        RestingPlace wanted = wanted();
        if (!Routines.load(level, BlockPos.containing(wanted.at()))) return false;
        spot = wanted;
        var mod = StoryNpcsAccess.mod(npc);
        if (mod != null && step.getActivity().rests()) {
            RestingPlace seat = freeSeat(wanted);
            spot = seat != null ? seat : RestingPlace.onGround(npc, wanted, pos -> mod.getRoutines().isTaken(npc, pos));
            mod.getRoutines().take(npc, spot.pos());
        }
        return true;
    }

    /** The nearest free seat or bed, or null when there is none or it does not rest. */
    private @Nullable RestingPlace freeSeat(RestingPlace wanted) {
        var mod = StoryNpcsAccess.mod(npc);
        if (mod == null || !step.getActivity().rests()) return null;
        return RestingPlace.find(npc, step.getActivity(), wanted.at(), step.getPlace() == null ? null : step.getPlace().yaw(),
                step.search(), pos -> mod.getRoutines().isTaken(npc, pos));
    }

    // ---- going there ----

    private void go() {
        if (!(npc.level() instanceof ServerLevel level)) return;
        if (spot == null && !findSpot(level)) return;
        if (isThere()) {
            walk.forget();
            settle();
            return;
        }
        if (!Routines.isSeen(level, npc.position())) {
            if (!Routines.load(level, BlockPos.containing(spot.at()))) return;
            if (!Routines.isSeen(level, spot.at())) {
                appear(spot.at());
                settle();
                return;
            }
            // Somebody waits there: they see it come.
            if (npc.position().distanceTo(spot.at()) > ServerSettings.ROUTINES_CATCH_UP_BLOCKS.get()) {
                Vec3 corner = corner(level, spot.at());
                if (corner != null) {
                    walk.forget();
                    appear(corner);
                }
            }
        }
        if (walk.isPending() || npc.simulationCapabilityPeriod(SimulationScheduler.Capability.PATHING) < 0) return;
        List<Vec3> approaches = spot.approaches(npc);
        if (ways >= MAX_WAYS || approaches.isEmpty()) {
            // Locked in, or walled up. The day goes on all the same.
            ways = 0;
            if (Routines.load(level, BlockPos.containing(spot.at()))) {
                appear(spot.at());
                settle();
            }
            return;
        }
        Vec3 to = approaches.get(ways % approaches.size());
        walk.send(new NpcErrandGoal.Errand("routine", to, null, step == null ? 1 : step.pace(), arrived -> {
            if (arrived && isThere()) settle();
            else {
                ways++;
                pauseUntil = npc.level().getGameTime() + RETRY;
            }
        }));
    }

    private boolean isThere() {
        double dx = npc.getX() - spot.at().x;
        double dz = npc.getZ() - spot.at().z;
        double flat = Math.sqrt(dx * dx + dz * dz);
        // Beside a bed can also mean beside its foot.
        double near = spot.block() == null ? AT_SPOT : step != null && step.getActivity() == Activity.SLEEP ? BESIDE + 1 : BESIDE;
        return flat <= near + Math.max(0, npc.getBbWidth() - 0.6) / 2 && Math.abs(npc.getY() - spot.at().y) < 1.7;
    }

    private void appear(Vec3 at) {
        npc.getNavigation().stop();
        npc.snapTo(at.x, at.y, at.z, npc.getYRot(), 0);
        npc.fallDistance = 0;
    }

    /** Somewhere not far from there, on the ground, where nobody sees it appear. */
    private @Nullable Vec3 corner(ServerLevel level, Vec3 there) {
        for (int i = 0; i < CORNER_TRIES; i++) {
            double angle = npc.getRandom().nextDouble() * Math.PI * 2;
            double far = CORNER_NEAR + npc.getRandom().nextDouble() * (CORNER_FAR - CORNER_NEAR);
            BlockPos pos = BlockPos.containing(there.x + Math.cos(angle) * far, there.y, there.z + Math.sin(angle) * far);
            if (!level.isPositionEntityTicking(pos)) continue;
            pos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos);
            if (Math.abs(pos.getY() - there.y) > 12 || !RestingPlace.canStand(npc, pos)) continue;
            Vec3 at = Vec3.atBottomCenterOf(pos);
            if (!Routines.isSeen(level, at, 12) && level.players().stream().noneMatch(player -> sees(level, player, at))) return at;
        }
        return null;
    }

    private boolean sees(ServerLevel level, ServerPlayer player, Vec3 at) {
        return !player.isSpectator() && player.distanceToSqr(at) < 128 * 128
                && level.clip(new ClipContext(player.getEyePosition(), at.add(0, npc.getBbHeight() * 0.9, 0),
                        ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
    }

    /** A path has many places; from far away nobody walks to it. */
    private void joinPath() {
        settled = true;
        show();
        WaypointPath path = npc.getDefinition().map(def -> def.getAi().getWaypointPath()).orElse(null);
        if (path == null || path.size() == 0 || !(npc.level() instanceof ServerLevel level)) return;
        Vec3 nearest = path.getWaypoints().stream().map(point -> new Vec3(point.x(), point.y(), point.z()))
                .min(Comparator.comparingDouble(npc::distanceToSqr)).orElseThrow();
        if (nearest.closerThan(npc.position(), 32) || !nearest.closerThan(npc.position(), RoutinePlace.MAX_DISTANCE)
                || Routines.isSeen(level, npc.position()) || Routines.isSeen(level, nearest)) return;
        if (Routines.load(level, BlockPos.containing(nearest))) appear(nearest);
    }

    // ---- being there ----

    private void settle() {
        settled = true;
        ways = 0;
        npc.getNavigation().stop();
        npc.setDeltaMovement(Vec3.ZERO);
        if (step == null || step.movement(plain()) != NpcAi.MovementType.WANDERING) {
            appear(spot.at());
            npc.face(spot.yaw());
            // Or it would take one more step to where it was going.
            npc.getMoveControl().setWantedPosition(spot.at().x, spot.at().y, spot.at().z, 0);
        }
        if (step == null) return; // back home
        show();
        if (step.getActivity() == Activity.SLEEP && spot.block() != null) {
            npc.startSleeping(spot.block());
            npc.face(spot.yaw());
        }
    }

    /** Off the seat or out of the bed, to go somewhere else. */
    private void getUp() {
        if (!settled) return;
        settled = false;
        if (step == null) return;
        // The game knows how to leave a bed of the world, but not one that is only in a look.
        boolean besideIt = isOn(Activity.SIT) || npc.isSleeping() && spot != null && spot.block() != null
                && !RestingPlace.isBed(npc.level().getBlockState(spot.block()));
        if (npc.isSleeping()) npc.stopSleeping();
        show();
        if (besideIt) {
            List<Vec3> beside = spot.approaches(npc);
            if (!beside.isEmpty()) appear(beside.get(0));
        }
    }

    private boolean isOn(Activity activity) {
        return step.getActivity() == activity && spot != null && spot.block() != null
                && npc.position().closerThan(spot.at(), 1);
    }

    private void stay(long now) {
        double away = npc.position().distanceTo(spot.at());
        if (step.movement(plain()) == NpcAi.MovementType.WANDERING) {
            int range = npc.getDefinition().map(def -> def.getAi().getWalkingRange()).orElse(10);
            if (away > range + 32) setOutAgain();
            return;
        }
        if (step.getActivity() == Activity.WORK && (isWorking(now) || NpcAuthoredBehaviorGoals.wantsShelter(npc)
                || npc.getDefinition().map(def -> def.getAi().isSeekShade()).orElse(false))) return;
        if (step.getActivity().rests() && spot.block() == null && now >= nextLookForSeat) {
            nextLookForSeat = now + LOOK_FOR_SEAT;
            if (freeSeat(wanted()) != null) { // somebody has left
                setOutAgain();
                return;
            }
        }
        boolean gotUp = step.getActivity() == Activity.SLEEP && spot.block() != null && !npc.isSleeping();
        if (away > AWAY || gotUp || !spot.isStillThere(npc, step.getActivity())) {
            if (gotUp) pauseUntil = now + WIDE_AWAKE;
            setOutAgain();
        } else if (away > 0.05 && !npc.isSleeping()) {
            if (away > 1) {
                setOutAgain();
            } else {
                appear(spot.at());
                npc.face(spot.yaw());
            }
        }
    }

    private boolean isWorking(long now) {
        NpcWorker worker = npc.getWorker();
        return worker != null && (npc.getPersistentData().contains(NpcWorker.POST_KEY) || worker.wantsToMove(now));
    }

    private void setOutAgain() {
        getUp();
        leaveSpot();
    }

    /** It leaves the world for good: nobody else would free the bed. */
    public void leave(boolean forGood) {
        if (forGood && npc.isSleeping()) npc.stopSleeping();
        leaveSpot();
        walk.forget();
    }
}
