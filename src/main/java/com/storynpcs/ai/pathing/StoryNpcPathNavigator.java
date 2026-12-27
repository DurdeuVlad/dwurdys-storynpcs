package com.storynpcs.ai.pathing;

import com.storynpcs.runtime.site.SiteSight;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * High-reliability ground path navigator for StoryNPCs that eliminates wedging, corner-sticking,
 * and positional stagnation via generous waypoint thresholds, clearance validation, and progressive unstick recovery.
 */
public class StoryNpcPathNavigator extends GroundPathNavigation {

    private final NpcStuckDetector stuckDetector = new NpcStuckDetector(20, 0.04);
    private int unstuckAttemptCooldown = 0;

    /**
     * P4-2: an outstanding queued path request, if any. While set, the
     * navigator reports itself in-progress so goals do not re-issue
     * overlapping requests. Execution payload — coordinates snapshot plus
     * speed — lives here; the scheduler queue only orders request ids.
     */
    private record PendingPath(java.util.UUID requestId, double x, double y, double z, double speed) {}

    private PendingPath pendingPath;
    /** True while vanilla's tick runs; it needs the state of the live path alone, see {@link #tick()}. */
    private boolean followingPath;
    private long navRevision;

    public StoryNpcPathNavigator(Mob mob, Level level) {
        super(mob, level);
    }

    /**
     * Enqueue the path computation on the mod's bounded scheduler instead of
     * computing synchronously (P4-2). Returns {@code true} when the request
     * was accepted; on {@code QUEUE_FULL} the request is dropped explicitly
     * (counted in {@code droppedRequests}) and the issuing goal re-issues on
     * its own repath throttle — degraded, never an unbounded synchronous
     * compute. Client-side calls compute synchronously (no queue).
     */
    @Override
    public boolean moveTo(double x, double y, double z, double speed) {
        if (shouldBypassQueue()) {
            return super.moveTo(x, y, z, speed);
        }
        return enqueue(x, y, z, speed);
    }

    @Override
    public boolean moveTo(net.minecraft.world.entity.Entity entity, double speed) {
        if (shouldBypassQueue()) {
            return super.moveTo(entity, speed);
        }
        // Snapshot the entity's current position — the queue contract carries
        // immutable targets, never live world references.
        return enqueue(entity.getX(), entity.getY(), entity.getZ(), speed);
    }

    private boolean shouldBypassQueue() {
        if (this.level.isClientSide()
                || !(this.mob instanceof com.storynpcs.entity.StoryNpcEntity npc)) {
            return true;
        }
        var mod = com.storynpcs.StoryNpcsAccess.mod(npc);
        return mod == null || mod.getPathScheduler() == null;
    }

    /**
     * @return {@code true} when the request was queued (the deferred compute
     *         runs on the server-tick drain); {@code false} when the bounded
     *         queue rejected it — callers treat both as "handled" (no
     *         synchronous fallback), the goal's repath throttle retries.
     */
    private boolean enqueue(double x, double y, double z, double speed) {
        var npc = (com.storynpcs.entity.StoryNpcEntity) this.mob;
        var scheduler = com.storynpcs.StoryNpcsAccess.mod(npc).getPathScheduler();
        var requestId = java.util.UUID.randomUUID();
        var pending = new PendingPath(requestId, x, y, z, speed);
        // A newer moveTo supersedes: drop the actor's still-queued requests so
        // repath bursts cannot accumulate zombies toward QUEUE_FULL.
        scheduler.cancelActor(npc.getUUID());
        // Combat actors jump ambient traffic — deterministic priority order.
        int priority = npc.getThreatManager().getCurrentTarget().isPresent() ? 10 : 0;
        // Deterministic pseudo-key for the level so PathTarget stays honest;
        // the monotonic revision lets cancelStale drop superseded generations.
        var levelKey = java.util.UUID.nameUUIDFromBytes(
                this.level.dimension().identifier().toString()
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var outcome = scheduler.submit(new com.storynpcs.sim.PathScheduler.PathRequest(
                requestId, npc.getUUID(),
                new com.storynpcs.sim.PathScheduler.PathTarget(
                        net.minecraft.util.Mth.floor(x), net.minecraft.util.Mth.floor(y),
                        net.minecraft.util.Mth.floor(z), levelKey),
                priority, ++this.navRevision, this.level.getGameTime()));
        if (outcome == com.storynpcs.sim.PathScheduler.SubmitOutcome.QUEUE_FULL) {
            // The superseded request was already purged by cancelActor — its
            // pending marker would otherwise pin isDone() false forever.
            this.pendingPath = null;
            return false; // explicit degrade — the bound is real
        }
        this.pendingPath = pending;
        return true;
    }

    /**
     * Server-tick drain entry: executes the queued request if it is still the
     * navigator's live pending entry (a newer submission supersedes; a
     * cancelled/removed actor's request resolves to nothing).
     */
    public boolean executePending(java.util.UUID requestId) {
        var pending = this.pendingPath;
        if (pending == null || !pending.requestId().equals(requestId)) {
            return false; // superseded or cancelled — drop explicitly
        }
        this.pendingPath = null;
        return super.moveTo(pending.x(), pending.y(), pending.z(), pending.speed());
    }

    @Override
    public void tick() {
        // A queued request reports not-done but holds no live Path — vanilla's
        // tick tail would dereference path.getNextEntityPos unconditionally.
        // Skip the tick while the pending window covers an absent/finished
        // path; a still-live in-flight path keeps ticking normally until the
        // drain swaps it.
        if (this.pendingPath != null && (this.path == null || this.path.isDone())) {
            return;
        }
        // The live path can end inside this tick. Vanilla then asks isDone()
        // before reading the next node, and must not be told "not done"
        // because of the queued request: that read past the path's end and
        // crashed the server.
        this.followingPath = true;
        try {
            super.tick();
        } finally {
            this.followingPath = false;
        }
        walkThroughDoorway();
    }

    /** Ticks between two looks for a shortcut on the way to the same waypoint; an NPC walks less than a block in this time. */
    private static final int SHORTCUT_PERIOD = 4;

    /** How far in front of a doorway NPCs let each other go first. */
    private static final double DOORWAY_QUEUE = 2.5;

    /** One at a time, and through the middle. NPCs that push in together block each other. */
    private void walkThroughDoorway() {
        if (this.path == null || this.path.isDone()) {
            return;
        }
        int next = this.path.getNextNodeIndex();
        for (int i = next; i < Math.min(next + 2, this.path.getNodeCount()); i++) {
            BlockPos pos = this.path.getNodePos(i);
            Vec3 gap = doorGap(pos);
            if (gap == null) {
                continue;
            }
            if (isSomebodyFirst(pos, gap)) {
                this.stuckDetector.reset();
                this.mob.getMoveControl().setWantedPosition(
                        this.mob.getX(), this.mob.getY(), this.mob.getZ(), this.speedModifier);
            } else {
                Node to = this.path.getNode(next);
                boolean alongX = i > next && to.x != pos.getX();
                boolean alongZ = i > next && !alongX;
                this.mob.getMoveControl().setWantedPosition(alongX ? to.x + 0.5 : gap.x, to.y,
                        alongZ ? to.z + 0.5 : gap.z, this.speedModifier);
            }
            return;
        }
    }

    private boolean isSomebodyFirst(BlockPos door, Vec3 gap) {
        double mine = this.mob.position().distanceToSqr(gap);
        if (mine > DOORWAY_QUEUE * DOORWAY_QUEUE) {
            return false;
        }
        return !this.level.getEntitiesOfClass(com.storynpcs.entity.StoryNpcEntity.class,
                new AABB(door).inflate(DOORWAY_QUEUE), other -> {
                    double theirs = other.position().distanceToSqr(gap);
                    return other != this.mob
                            // Whoever cannot get on must not keep the others waiting.
                            && !(other.getNavigation() instanceof StoryNpcPathNavigator nav && nav.stuckDetector.isStuck())
                            && (theirs < mine || (theirs == mine && other.getId() < this.mob.getId()))
                            && isAboutToCross(other, door);
                }).isEmpty();
    }

    /** Whether the NPC's path leads through this block next, and it has not passed the middle of it yet. */
    public static boolean isAboutToCross(Mob npc, BlockPos pos) {
        Path path = npc.getNavigation().getPath();
        if (path == null || path.isDone()) {
            return false;
        }
        int next = path.getNextNodeIndex();
        for (int i = next; i < Math.min(next + 3, path.getNodeCount()); i++) {
            if (path.getNodePos(i).equals(pos)) {
                return true;
            }
        }
        // The path moves on to the next block while the NPC is still in front of this one.
        if (next == 0 || !path.getNodePos(next - 1).equals(pos)) {
            return false;
        }
        Node beyond = path.getNextNode();
        double towardsX = beyond.x - pos.getX();
        double towardsZ = beyond.z - pos.getZ();
        return (npc.getX() - pos.getX() - 0.5) * towardsX + (npc.getZ() - pos.getZ() - 0.5) * towardsZ < 0;
    }

    /**
     * Middle of the free part of a doorway, or {@code null} if there is no door.
     * An open door takes three sixteenths of its block, so an NPC that aims for
     * the middle of the block runs into the edge of the door.
     */
    private Vec3 doorGap(BlockPos pos) {
        BlockState state = SiteSight.blocks(this.mob).getBlockState(pos);
        if (!(state.getBlock() instanceof DoorBlock)) {
            return null;
        }
        Vec3 middle = Vec3.atBottomCenterOf(pos);
        var shape = state.getCollisionShape(this.level, pos);
        if (shape.isEmpty() || !state.getValue(DoorBlock.OPEN)) {
            return middle;
        }
        AABB door = shape.bounds();
        return door.getXsize() < door.getZsize()
                ? middle.add(door.minX > 0.5 ? (door.minX - 1) / 2 : door.maxX / 2, 0, 0)
                : middle.add(0, 0, door.minZ > 0.5 ? (door.minZ - 1) / 2 : door.maxZ / 2);
    }

    /** Whether the NPC stands in front of the doorway, or in it, and can walk on without touching the frame. */
    private boolean isLinedUp(Vec3 gap, Node from, Node to) {
        double offset = from.x != to.x ? this.mob.getZ() - gap.z : this.mob.getX() - gap.x;
        return Math.abs(offset) < 0.15;
    }

    /**
     * Whether the NPC has walked to the end of a path to this place. That can be about
     * two blocks away from it, and more for a giant: a path may end one block early, and
     * its last block counts as reached from {@link #reach()} away. Another path to the
     * same place would end at once, so no goal may wait for the NPC to get any closer.
     */
    public boolean hasLedTo(double x, double z) {
        if (this.path == null || !isDone() || !this.path.canReach()) {
            return false;
        }
        BlockPos target = this.path.getTarget();
        Node end = this.path.getEndNode();
        // Where it stopped, not only that it stopped: getting unstuck skips parts of a path.
        double slack = reach() + 0.5;
        return end != null && target.getX() == Mth.floor(x) && target.getZ() == Mth.floor(z)
                && Math.abs(this.mob.getX() - end.x - 0.5) < slack
                && Math.abs(this.mob.getZ() - end.z - 0.5) < slack
                && Math.abs(this.mob.getY() - end.y) < 1.5;
    }

    /** How near a block of the path must be to count as reached. */
    private double reach() {
        return Math.max(0.85D, (double) this.mob.getBbWidth() * 1.25D);
    }

    /** From so near the middle of a block, the way to the next one is free; the game counts with the same distance. */
    private double middle() {
        double width = this.mob.getBbWidth();
        return width > 0.75 ? width / 2 : 0.75 - width / 2;
    }

    @Override
    public boolean isDone() {
        // A queued request is in-progress navigation: report not-done so
        // goals keep their repath throttle instead of re-issuing.
        return (this.pendingPath == null || this.followingPath) && super.isDone();
    }

    @Override
    public boolean isInProgress() {
        return this.pendingPath != null || super.isInProgress();
    }

    @Override
    public void stop() {
        if (this.pendingPath != null) {
            this.pendingPath = null;
            if (this.mob instanceof com.storynpcs.entity.StoryNpcEntity npc) {
                var mod = com.storynpcs.StoryNpcsAccess.mod(npc);
                if (mod != null) {
                    mod.getPathScheduler().cancelActor(npc.getUUID());
                }
            }
        }
        super.stop();
    }

    /** Goals of a fight let an enemy go beyond this distance. */
    private static final float CHASE_RANGE = 32.0F;

    private float farthestWay;

    /** On an errand the way out of the house and round the next one counts as well. */
    private static final float ERRAND_RANGE = 64.0F;
    private static final float ERRAND_EFFORT = 4.0F;

    private boolean onErrand;

    /** Looks farther and longer for ways, for somebody who has to be somewhere else. */
    public void setOnErrand(boolean onErrand) {
        this.onErrand = onErrand;
        this.setMaxVisitedNodesMultiplier(onErrand ? ERRAND_EFFORT : 1);
    }

    /** From now on ways are looked for at least this far, however little the NPC notices of enemies. */
    @Override
    public void setRequiredPathLength(float blocks) {
        if (blocks <= this.farthestWay) return;
        this.farthestWay = blocks;
        super.setRequiredPathLength(blocks);
    }

    /**
     * Path requests also run between two ticks of the NPC, when it has its authored hitbox. In a fight a way is
     * looked for as far as the NPC follows, not only as far as it notices enemies: the way out of a room and round
     * the house can be longer than that.
     */
    @Override
    protected Path createPath(java.util.Set<BlockPos> targets, int range,
                                                                   boolean above, int accuracy, float maxDistance) {
        if (!(this.mob instanceof com.storynpcs.entity.StoryNpcEntity npc)) {
            return super.createPath(targets, range, above, accuracy, maxDistance);
        }
        boolean chasing = !this.onErrand && npc.getThreatManager().getCurrentTarget().isPresent();
        if (chasing) setRequiredPathLength(CHASE_RANGE);
        float distance = Math.max(maxDistance, Math.max(this.onErrand ? ERRAND_RANGE : 0, this.farthestWay));
        return npc.withWalkingBody(() -> super.createPath(targets, range, above, accuracy, distance));
    }

    /** The end of a way can be a floor that only this NPC and its players see. */
    @Override
    public boolean isStableDestination(BlockPos pos) {
        var seen = SiteSight.blocks(this.mob);
        return seen == this.level ? super.isStableDestination(pos) : seen.getBlockState(pos.below()).isSolidRender();
    }

    /** How high to step: a floor that only this NPC and its players see counts as well. */
    @Override
    protected double getGroundY(Vec3 at) {
        var seen = SiteSight.blocks(this.mob);
        BlockPos pos = BlockPos.containing(at);
        return seen == this.level ? super.getGroundY(at)
                : seen.getBlockState(pos.below()).isAir() ? at.y : WalkNodeEvaluator.getFloorLevel(seen, pos);
    }

    /**
     * The game looks for the ground below a place in the air, in the world itself. Where the NPC sees other
     * blocks, the place is meant as it is.
     */
    @Override
    public Path createPath(BlockPos pos, int accuracy) {
        var view = SiteSight.of(this.mob);
        return view == null || view.around(pos) == null ? super.createPath(pos, accuracy)
                : this.createPath(java.util.Set.of(pos), 8, false, accuracy);
    }

    @Override
    protected PathFinder createPathFinder(int maxVisitedNodes) {
        this.nodeEvaluator = new StoryNpcNodeEvaluator();
        this.nodeEvaluator.setCanPassDoors(true);
        this.nodeEvaluator.setCanOpenDoors(true);
        return new PathFinder(this.nodeEvaluator, maxVisitedNodes);
    }

    public NpcStuckDetector getStuckDetector() {
        return stuckDetector;
    }

    @Override
    protected void followThePath() {
        if (this.path == null || this.path.isDone()) {
            stuckDetector.reset();
            return;
        }

        Vec3 mobPos = this.getTempMobPos();
        int nodeCount = this.path.getNodeCount();
        int currentIndex = this.path.getNextNodeIndex();

        // 1. Waypoint Advancement with generous radius
        Vec3i currentPos = this.path.getNextNodePos();
        double dx = Math.abs(this.mob.getX() - (currentPos.getX() + 0.5));
        double dz = Math.abs(this.mob.getZ() - (currentPos.getZ() + 0.5));
        double dy = Math.abs(this.mob.getY() - currentPos.getY());

        double advanceRadius = reach();

        boolean reachedWaypoint = (dx < advanceRadius && dz < advanceRadius && dy < 1.5D);

        // 2. Plane-Cross check (advance if entity has already passed the current node along the path)
        if (!reachedWaypoint && currentIndex + 1 < nodeCount) {
            Node currentNode = this.path.getNode(currentIndex);
            Node nextNode = this.path.getNode(currentIndex + 1);

            double pathVecX = nextNode.x - currentNode.x;
            double pathVecZ = nextNode.z - currentNode.z;
            double pathLenSq = pathVecX * pathVecX + pathVecZ * pathVecZ;

            if (pathLenSq > 0.1) {
                double toMobX = this.mob.getX() - (currentNode.x + 0.5);
                double toMobZ = this.mob.getZ() - (currentNode.z + 0.5);
                double projection = (toMobX * pathVecX + toMobZ * pathVecZ) / pathLenSq;

                // Mob has advanced beyond the perpendicular plane of the current node
                if (projection > 0.25) {
                    reachedWaypoint = true;
                }
            }
        }

        // The end of a thin wall lies between this block and the next: go round it, not into it.
        if (reachedWaypoint && currentIndex + 1 < nodeCount && Math.max(dx, dz) > middle()) {
            reachedWaypoint = PathClearanceValidator.isPathClear(this.level, this.mob, mobPos,
                    this.path.getEntityPosAtNode(this.mob, currentIndex + 1), this.mob.getBbWidth(), this.mob.getBbHeight());
        }

        // A doorway is narrow: line up with it first, then walk through its middle.
        if (reachedWaypoint && currentIndex + 1 < nodeCount) {
            Node currentNode = this.path.getNode(currentIndex);
            Node nextNode = this.path.getNode(currentIndex + 1);
            Vec3 gap = doorGap(nextNode.asBlockPos());
            if (gap == null) {
                gap = doorGap(currentNode.asBlockPos());
            }
            reachedWaypoint = gap == null || isLinedUp(gap, currentNode, nextNode);
        }

        if (reachedWaypoint) {
            this.path.advance();
            stuckDetector.reset();
        }

        // 3. Safe Corner Shortcut Optimization (skip forward only with full swept-box clearance).
        // The check costs more than the walking itself, so it runs at every new waypoint and
        // otherwise only every few ticks.
        if (!this.path.isDone()
                && (reachedWaypoint || (this.mob.tickCount + this.mob.getId()) % SHORTCUT_PERIOD == 0)) {
            int lookAheadLimit = Math.min(this.path.getNextNodeIndex() + 4, nodeCount);
            for (int targetIdx = lookAheadLimit - 1; targetIdx > this.path.getNextNodeIndex(); targetIdx--) {
                Vec3 targetNodePos = this.path.getEntityPosAtNode(this.mob, targetIdx);
                if (PathClearanceValidator.isPathClear(this.level, this.mob, mobPos, targetNodePos, this.mob.getBbWidth(), this.mob.getBbHeight())) {
                    this.path.setNextNodeIndex(targetIdx);
                    break;
                }
            }
        }

        // 4. Stuck Detection & Progressive Recovery Execution
        if (unstuckAttemptCooldown > 0) {
            unstuckAttemptCooldown--;
        }

        NpcStuckDetector.RecoveryAction action = stuckDetector.update(
                this.mob.getX(),
                this.mob.getY(),
                this.mob.getZ(),
                !this.isDone()
        );

        if (action != NpcStuckDetector.RecoveryAction.NONE && unstuckAttemptCooldown == 0) {
            handleRecoveryAction(action);
        }
    }

    private void handleRecoveryAction(NpcStuckDetector.RecoveryAction action) {
        switch (action) {
            case JUMP_ASSIST -> {
                // If stuck at a step or ledge, jump
                this.mob.getJumpControl().jump();
                this.unstuckAttemptCooldown = 5;
            }
            case ADVANCE_NODE -> {
                // Skip problematic waypoint
                if (this.path != null && !this.path.isDone()) {
                    this.path.advance();
                }
                this.unstuckAttemptCooldown = 8;
            }
            case REPATH -> {
                // Force path recalculation around obstacle
                this.recomputePath();
                this.unstuckAttemptCooldown = 15;
            }
            case NUDGE -> {
                // Apply evasive velocity impulse towards current target node
                if (this.path != null && !this.path.isDone()) {
                    Vec3i targetPos = this.path.getNextNodePos();
                    double nx = (targetPos.getX() + 0.5) - this.mob.getX();
                    double nz = (targetPos.getZ() + 0.5) - this.mob.getZ();
                    double len = Math.sqrt(nx * nx + nz * nz);
                    if (len > 0.01) {
                        this.mob.setDeltaMovement(this.mob.getDeltaMovement().add(
                                (nx / len) * 0.2D,
                                0.25D,
                                (nz / len) * 0.2D
                        ));
                    }
                }
                this.unstuckAttemptCooldown = 10;
            }
            case EMERGENCY_UNSTUCK -> {
                // Teleport to nearest safe walkable block
                if (this.path != null && !this.path.isDone()) {
                    Vec3i targetPos = this.path.getNextNodePos();
                    if (tryEmergencyUnstuck(targetPos)) {
                        this.stuckDetector.reset();
                    }
                }
                this.unstuckAttemptCooldown = 20;
            }
        }
    }

    private boolean tryEmergencyUnstuck(Vec3i nearPos) {
        BlockPos.MutableBlockPos testPos = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 1; dy >= -1; dy--) {
                    testPos.set(nearPos.getX() + dx, nearPos.getY() + dy, nearPos.getZ() + dz);
                    if (isSafeStandPosition(testPos)) {
                        this.mob.snapTo(testPos.getX() + 0.5D, testPos.getY(), testPos.getZ() + 0.5D, this.mob.getYRot(), this.mob.getXRot());
                        this.mob.getNavigation().stop();
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean isSafeStandPosition(BlockPos pos) {
        BlockPos below = pos.below();
        var seen = SiteSight.blocks(this.mob);
        BlockState stateBelow = seen.getBlockState(below);
        BlockState stateAt = seen.getBlockState(pos);
        BlockState stateAbove = seen.getBlockState(pos.above());

        if (!stateBelow.isSolid() || stateAt.isSolid() || stateAbove.isSolid()) {
            return false;
        }

        AABB box = this.mob.getBoundingBox().move(
                (pos.getX() + 0.5D) - this.mob.getX(),
                (double) pos.getY() - this.mob.getY(),
                (pos.getZ() + 0.5D) - this.mob.getZ()
        );

        return this.level.noCollision(this.mob, box);
    }
}
