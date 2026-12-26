package com.storynpcs.runtime.job;

import com.storynpcs.domain.schematic.BuildPlan;
import com.storynpcs.domain.schematic.HandBuildOrder;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.service.SchematicBuildService;
import com.storynpcs.service.SchematicPlacer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Puts up a building by hand, and repairs it. Goes through the building again
 * and again and stops at every block that is missing or wrong; whatever is in
 * order costs only a look.
 */
final class BuilderWork implements NpcWork {

    /** Fewest blocks looked at in one go. A pass over a larger building takes at most {@link #LOOKS_PER_PASS} goes. */
    private static final int MIN_LOOK = 512;
    private static final int LOOKS_PER_PASS = 100;
    /** How far an NPC reaches beyond the wall in front of it. */
    private static final double ARM = 3.4;
    /** Pause before the next look when a block could not be placed yet. */
    private static final int BLOCKED_PAUSE = 40;
    /** After so many passes a block goes where an animal or another NPC stands. */
    private static final int PATIENCE = 5;
    /** A block that does not hold, like a torch without a wall, is given up after so many tries... */
    private static final int MAX_TRIES = 3;
    /** ...and tried again after this time. */
    private static final int RETRY_AFTER = 6_000;
    /** Pause before the next look whether the old building is gone. */
    private static final int OLD_BUILDING_PAUSE = 200;
    /** Most blocks at once for an NPC that works without walking. */
    private static final int MAX_IN_PLACE = 512;

    private static final List<Property<?>> SHAPING = List.of(
            BlockStateProperties.FACING, BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.FACING_HOPPER,
            BlockStateProperties.AXIS, BlockStateProperties.HORIZONTAL_AXIS, BlockStateProperties.HALF,
            BlockStateProperties.DOUBLE_BLOCK_HALF, BlockStateProperties.SLAB_TYPE, BlockStateProperties.BED_PART,
            BlockStateProperties.DOOR_HINGE, BlockStateProperties.ATTACH_FACE, BlockStateProperties.ROTATION_16);

    private final StoryNpcEntity npc;
    private final ServerLevel level;
    private final Schematic schematic;
    private final BuildSite site;
    private final boolean maintain;
    private final int blocksPerSecond;
    private final int restTicks;
    private final SchematicBuildService reports;

    private final SchematicPlacer placer;
    private final List<BuildPlan.Placement> cells;
    private final HandBuildOrder.Bounds box;
    private final Map<BlockPos, Integer> cellAt = new HashMap<>();
    private final Map<BlockPos, Schematic.BlockEntityRecord> contents = new HashMap<>();

    private int cursor;
    private long nextPassAt;
    /** Blocks that somebody stood in the way of in this pass, and how often that happened. */
    private final Map<Integer, Integer> waits = new HashMap<>();
    private boolean blocked;
    /** The builder itself stood in the way in this pass. */
    private boolean standsInTheWay;
    private int skippedUnloaded;
    /** Blocks placed in this pass and in the one before; one that is wrong again right away does not hold. */
    private Set<Integer> placed = new HashSet<>();
    private Set<Integer> placedBefore = new HashSet<>();
    private final Map<Integer, Integer> tries = new HashMap<>();
    private long retryAt;
    private double owed;
    /** Blocks placed with one swing. */
    private final List<BlockPos> changed = new ArrayList<>();

    BuilderWork(StoryNpcEntity npc, ServerLevel level, Schematic schematic, BuildSite site,
                com.storynpcs.domain.job.JobConfig job, SchematicBuildService reports) {
        this.npc = npc;
        this.level = level;
        this.schematic = schematic;
        this.site = site;
        this.maintain = site.isKeptInRepair(job.isBuildMaintain());
        this.blocksPerSecond = job.getBuildBlocksPerSecond();
        this.restTicks = Math.max(20, job.getTickPeriod());
        this.reports = reports;
        this.placer = new SchematicPlacer(level, site.origin(), site.turns());
        BuildPlan plan = BuildPlan.of(schematic, site.turns());
        this.cells = HandBuildOrder.of(plan.placements(),
                cell -> placer.state(cell).map(BuilderWork::needsSupport).orElse(true));
        this.box = cells.isEmpty() ? new HandBuildOrder.Bounds(0, 0, 0, 0, 0, 0) : HandBuildOrder.bounds(cells);
        for (int i = 0; i < cells.size(); i++) {
            cellAt.put(placer.at(cells.get(i)), i);
        }
        for (var record : plan.blockEntities()) {
            contents.put(site.origin().offset(record.x(), record.y(), record.z()), record);
        }
    }

    private static boolean needsSupport(BlockState state) {
        Block block = state.getBlock();
        return block instanceof LadderBlock || block instanceof DoorBlock || block instanceof BedBlock
                || block instanceof CocoaBlock
                || state.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
    }

    @Override
    @Nullable
    public BlockPos next(long now) {
        if (site.isFinished() || now < nextPassAt || cells.isEmpty()) {
            return null;
        }
        if (cursor == 0 && site.isOwn()
                && npc.getOldBuilding().stands(npc, level, site.building(), schematic, site.origin())) {
            nextPassAt = now + OLD_BUILDING_PAUSE;
            return null;
        }
        int looks = Math.max(MIN_LOOK, cells.size() / LOOKS_PER_PASS);
        while (cursor < cells.size() && looks-- > 0) {
            if (needsWork(cursor, now)) {
                return placer.at(cells.get(cursor));
            }
            cursor++;
        }
        if (cursor >= cells.size()) {
            endPass(now);
        }
        return null;
    }

    private void endPass(long now) {
        cursor = 0;
        boolean clean = placed.isEmpty() && !blocked;
        nextPassAt = now + (blocked ? BLOCKED_PAUSE : restTicks);
        placedBefore = placed;
        placed = new HashSet<>();
        if (!blocked) {
            waits.clear();
        }
        blocked = false;
        standsInTheWay = false;
        if (clean) {
            reports.reportHandBuild(npc.getUUID(), null);
            if (!maintain) {
                site.finish(npc);
            }
        }
        skippedUnloaded = 0;
        if (now >= retryAt) {
            tries.clear();
            retryAt = now + RETRY_AFTER;
        }
    }

    private boolean needsWork(int index, long now) {
        BuildPlan.Placement cell = cells.get(index);
        BlockPos pos = placer.at(cell);
        if (!level.isLoaded(pos)) {
            skippedUnloaded++;
            blocked = true;
            return false;
        }
        BlockState wanted = placer.state(cell).orElse(null);
        if (wanted == null || isBuilt(level.getBlockState(pos), wanted) || placed.contains(index)
                || placer.isTaken(pos)) {
            return false;
        }
        if (placedBefore.remove(index)) {
            tries.merge(index, 1, Integer::sum);
        }
        if (tries.getOrDefault(index, 0) >= MAX_TRIES) {
            return false;
        }
        if (isInTheWay(index, pos, wanted)) {
            blocked = true;
            return false;
        }
        return true;
    }

    private boolean isInTheWay(int index, BlockPos pos, BlockState wanted) {
        if (level.isUnobstructed(wanted, pos, CollisionContext.empty())) {
            return false;
        }
        boolean itself = npc.getBoundingBox().intersects(new AABB(pos));
        standsInTheWay |= itself;
        boolean waitForThem = itself
                || !level.getEntitiesOfClass(Player.class, new AABB(pos)).isEmpty();
        return waits.merge(index, 1, Integer::sum) <= PATIENCE || waitForThem;
    }

    /** Whether the block is as built. Doors may stand open, fires may be out and grass may have grown. */
    static boolean isBuilt(BlockState found, BlockState wanted) {
        if (found == wanted) {
            return true;
        }
        if (!found.is(wanted.getBlock())) {
            return isSoil(found) && isSoil(wanted);
        }
        for (Property<?> property : SHAPING) {
            if (wanted.hasProperty(property) && !found.getValue(property).equals(wanted.getValue(property))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isSoil(BlockState state) {
        return state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK);
    }

    @Override
    public long place(BlockPos target) {
        Integer index = cellAt.get(target);
        return index == null ? target.asLong() : HandBuildOrder.place(cells.get(index), box);
    }

    private int depth(BlockPos target) {
        return box.depth(target.getX() - site.origin().getX(), target.getZ() - site.origin().getZ());
    }

    /** Whether any part of the NPC is within the walls. */
    private boolean standsInside() {
        AABB body = npc.getBoundingBox();
        return body.maxX > site.origin().getX() + box.minX() && body.minX < site.origin().getX() + box.maxX() + 1
                && body.maxZ > site.origin().getZ() + box.minZ() && body.minZ < site.origin().getZ() + box.maxZ() + 1;
    }

    @Override
    public boolean isInReach(BlockPos target) {
        double dx = npc.getX() - target.getX() - 0.5;
        double dz = npc.getZ() - target.getZ() - 0.5;
        int depth = depth(target);
        if (depth <= HandBuildOrder.FROM_OUTSIDE && standsInside()) {
            return false; // it would wall itself in
        }
        double reach = depth <= HandBuildOrder.FROM_OUTSIDE ? depth + ARM : ARM + 1;
        return dx * dx + dz * dz <= reach * reach && !npc.getBoundingBox().intersects(new AABB(target));
    }

    @Override
    public List<BlockPos> standsFor(BlockPos target) {
        int depth = depth(target);
        List<BlockPos> stands = new ArrayList<>();
        if (depth <= HandBuildOrder.FROM_OUTSIDE) {
            collectOutside(target, depth + 2, stands);
        }
        if (stands.isEmpty()) {
            for (BlockPos column : BlockPos.betweenClosed(target.offset(-2, 0, -2), target.offset(2, 0, 2))) {
                BlockPos stand = column.getX() == target.getX() && column.getZ() == target.getZ() ? null
                        : Footing.inColumn(level, column, 1, 8);
                if (stand != null) {
                    stands.add(stand);
                }
            }
        }
        BlockPos here = npc.blockPosition();
        stands.sort(Comparator.comparingDouble(stand -> stand.distSqr(here) + 2 * horizontal(stand, target)));
        return stands;
    }

    private static double horizontal(BlockPos a, BlockPos b) {
        int dx = a.getX() - b.getX();
        int dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }

    /** Free ground one or two steps in front of the walls next to the block. */
    private void collectOutside(BlockPos target, int maxDepth, List<BlockPos> stands) {
        BlockPos origin = site.origin();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            boolean alongX = side.getAxis() == Direction.Axis.X;
            int wall = switch (side) {
                case WEST -> target.getX() - origin.getX() - box.minX();
                case EAST -> origin.getX() + box.maxX() - target.getX();
                case NORTH -> target.getZ() - origin.getZ() - box.minZ();
                default -> origin.getZ() + box.maxZ() - target.getZ();
            } + 1;
            if (wall > maxDepth) {
                continue;
            }
            for (int out = 0; out <= 1; out++) {
                for (int along = -1; along <= 1; along++) {
                    BlockPos column = target.relative(side, wall + out)
                            .offset(alongX ? 0 : along, 0, alongX ? along : 0).atY(origin.getY());
                    BlockPos stand = Footing.inColumn(level, column, 3, 6);
                    if (stand != null) {
                        stands.add(stand);
                    }
                }
            }
        }
    }

    @Override
    public int work(BlockPos target, long now) {
        int pause = Math.max(5, 20 / blocksPerSecond);
        double perSwing = blocksPerSecond * pause / 20.0;
        owed = Math.min(owed, 1) + perSwing;
        long here = place(target);
        placeBlocks(now, pos -> place(pos) == here || isInReach(pos));
        reports.reportHandBuild(npc.getUUID(), new SchematicBuildService.BuildStatus(schematic.name(),
                level.dimension().identifier().toString(), cursor, cells.size(), skippedUnloaded, 0));
        return pause;
    }

    @Override
    public void workInPlace(int ticks, long now) {
        owed = Math.min(MAX_IN_PLACE, Math.max(1, owed + blocksPerSecond * ticks / 20.0));
        placeBlocks(now, pos -> true);
        owed = Math.min(owed, 1);
        if (standsInTheWay && !npc.isHired()) {
            BlockPos aside = restingPlace(npc.blockPosition());
            npc.teleportTo(aside.getX() + 0.5, aside.getY(), aside.getZ() + 0.5);
        }
    }

    private void placeBlocks(long now, Predicate<BlockPos> reachable) {
        changed.clear();
        placeUntilTired(now, reachable);
        BlockWork.checkPaths(level, changed);
    }

    private void placeUntilTired(long now, Predicate<BlockPos> reachable) {
        while (owed >= 1) {
            BlockPos pos = next(now);
            if (pos == null || !reachable.test(pos)) {
                return;
            }
            owed--;
            BlockState state = placer.state(cells.get(cursor)).orElseThrow();
            put(cursor, pos, state);
            Integer other = otherHalf(pos, state);
            if (other != null) {
                put(other, placer.at(cells.get(other)), placer.state(cells.get(other)).orElseThrow());
            }
            var sound = state.getSoundType(level, pos, npc);
            level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS,
                    (sound.getVolume() + 1.0F) / 3.0F, sound.getPitch() * 0.8F);
            cursor++;
        }
    }

    private void put(int index, BlockPos pos, BlockState state) {
        BlockState old = level.getBlockState(pos);
        if (!old.isAir() && !old.canBeReplaced()) {
            level.levelEvent(net.minecraft.world.level.block.LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(old));
        }
        BlockWork.set(level, pos, state);
        changed.add(pos);
        var record = contents.get(pos);
        if (record != null) {
            placer.applyBlockEntity(record);
        }
        placed.add(index);
        waits.remove(index);
    }

    /** The second half of a door, a bed or a tall plant, so that nobody sees it cut in two. */
    @Nullable
    private Integer otherHalf(BlockPos pos, BlockState state) {
        BlockPos other = null;
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            other = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER
                    ? pos.above() : pos.below();
        } else if (state.getBlock() instanceof BedBlock) {
            Direction toHead = state.getValue(BedBlock.FACING);
            other = pos.relative(state.getValue(BedBlock.PART) == BedPart.FOOT ? toHead : toHead.getOpposite());
        }
        Integer index = other == null ? null : cellAt.get(other);
        BlockState wanted = index == null || !level.isLoaded(other) ? null
                : placer.state(cells.get(index)).orElse(null);
        return wanted != null && wanted.is(state.getBlock())
                && !isBuilt(level.getBlockState(other), wanted) ? index : null;
    }

    @Override
    public BlockPos restingPlace(BlockPos post) {
        if (Footing.canStand(level, post) && (depth(post) <= 0 || cells.isEmpty())) {
            return post;
        }
        // The building stands where the builder stood: wait in front of it.
        List<BlockPos> stands = new ArrayList<>();
        collectOutside(post, Integer.MAX_VALUE, stands);
        return stands.stream().min(Comparator.comparingDouble(post::distSqr)).orElse(post);
    }

    @Override
    public void close() {
        reports.reportHandBuild(npc.getUUID(), null);
    }
}
