package com.storynpcs.runtime.job;

import com.storynpcs.config.ServerSettings;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;

/**
 * Walks through the field and makes the crops grow. With {@code farmHarvest}
 * the NPC also cuts what is ripe, sows it again and brings the harvest to a
 * chest or barrel beside the field.
 */
final class FarmerWork implements NpcWork {

    /** Crops that one swing makes grow, the same as for a farmer that stands still. */
    static final int GROWN_PER_SWING = 4;
    /** Longest round through the field; new crops are seen in the next round. */
    private static final int ROUND_TICKS = 1_200;
    /** Pause before the next look at a field where nothing is left to do. */
    private static final int IDLE_PAUSE = 100;
    /** Crops cut before the farmer walks to the chest. */
    private static final int ARMFUL = 12;
    /** Crops above each other, such as tomatoes that climb a rope. */
    private static final int CLIMBS = 2;
    /** How far a farmer beside the water reaches for what grows in it, like a player. */
    private static final double REACH_OVER_WATER = 4.5;

    private final StoryNpcEntity npc;
    private final ServerLevel level;
    private final Supplier<BlockPos> middle;
    private final com.storynpcs.domain.job.JobConfig job;
    private final boolean harvest;
    private final int swingPause;

    /** Crops that the farmer has not been to in this round. Without rounds it would never leave the first one. */
    private final List<BlockPos> crops = new ArrayList<>();
    private final WorkChests chests;
    private long listedAt = Long.MIN_VALUE / 2;
    private long nextLookAt;
    private BlockPos target;
    /** Cut since the last walk to the chest. */
    private int cut;
    /** The chest that took the last harvest. */
    private BlockPos chest;

    FarmerWork(StoryNpcEntity npc, ServerLevel level, com.storynpcs.domain.job.JobConfig job,
               Supplier<BlockPos> middle) {
        this.npc = npc;
        this.level = level;
        this.chests = new WorkChests(level);
        this.middle = middle;
        this.job = job;
        this.harvest = job.isFarmHarvest();
        this.swingPause = Math.max(8, job.getTickPeriod());
    }

    @Override
    @Nullable
    public BlockPos next(long now) {
        chests.tick(now);
        if (target != null && (target.equals(chest) ? cut > 0 : needsWork(target))) {
            return target;
        }
        target = null;
        if (cut >= ARMFUL) {
            return target = chest;
        }
        if (now < nextLookAt) {
            return null;
        }
        target = nearestCrop();
        if (target == null || now - listedAt > ROUND_TICKS) {
            listField(now);
            target = nearestCrop();
        }
        if (target == null && cut > 0) {
            target = chest; // the last armful of the day
        }
        if (target == null) {
            nextLookAt = now + Math.max(IDLE_PAUSE, swingPause);
        }
        return target;
    }

    private void listField(long now) {
        listedAt = now;
        crops.clear();
        chests.clear();
        BlockPos base = middle.get();
        double radius = radius(job.getWorkRadiusBlocks());
        int bound = (int) Math.ceil(radius);
        for (BlockPos pos : BlockPos.betweenClosed(base.offset(-bound, -1, -bound), base.offset(bound, 1, bound))) {
            if (!level.isLoaded(pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (isCrop(level, state)) {
                crops.add(pos.immutable());
                for (int up = 1; up <= CLIMBS && pos.getY() + up > base.getY() + 1
                        && isCrop(level, level.getBlockState(pos.above(up))); up++) {
                    crops.add(pos.above(up));
                }
            } else if (harvest && chests.isChest(state)) {
                chests.add(pos);
            }
        }
        crops.removeIf(pos -> !needsWork(pos));
    }

    private static boolean isCrop(ServerLevel level, BlockState state) {
        return state.getBlock() instanceof CropBlock || isOtherPlant(level, state);
    }

    /** A plant that is no crop for the game, but that farmers can make grow. */
    private static boolean isOtherPlant(ServerLevel level, BlockState state) {
        return state.getBlock() instanceof BonemealableBlock && WorkBlocks.is(level, state, WorkBlocks.FARMER_GROWS);
    }

    @Nullable
    private BlockPos nearestCrop() {
        BlockPos here = npc.blockPosition();
        while (!crops.isEmpty()) {
            BlockPos nearest = null;
            for (BlockPos pos : crops) {
                if (nearest == null || pos.distSqr(here) < nearest.distSqr(here)) {
                    nearest = pos;
                }
            }
            if (needsWork(nearest)) {
                return nearest;
            }
            crops.remove(nearest);
        }
        return null;
    }

    private boolean needsWork(BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof CropBlock crop)) {
            return canGrow(level, pos, state);
        }
        return crop.isMaxAge(state) ? harvest && hasRoomForHarvest() : crop.isValidBonemealTarget(level, pos, state, false);
    }

    /** With full chests the crops stay on the field. Without any chest the harvest is dropped. */
    private boolean hasRoomForHarvest() {
        return chests.isEmpty() || chests.hasRoom();
    }

    /** The lowest part of a plant, where the farmer goes for all of it. */
    private BlockPos root(BlockPos crop) {
        BlockPos root = crop;
        while (crop.getY() - root.getY() < CLIMBS && isCrop(level, level.getBlockState(root.below()))) {
            root = root.below();
        }
        return root;
    }

    private boolean isInWater(BlockPos root) { return !level.getFluidState(root).isEmpty(); }

    @Override
    public long place(BlockPos target) {
        return target.equals(chest) ? target.asLong() : root(target).asLong();
    }

    @Override
    public boolean isInReach(BlockPos target) {
        double dx = npc.getX() - target.getX() - 0.5;
        double dz = npc.getZ() - target.getZ() - 0.5;
        double reach = !target.equals(chest) && isInWater(root(target)) ? REACH_OVER_WATER : 2.0;
        return dx * dx + dz * dz <= reach * reach && Math.abs(npc.getY() - target.getY()) <= 2.5;
    }

    @Override
    public List<BlockPos> standsFor(BlockPos target) {
        BlockPos root = target.equals(chest) ? target : root(target);
        List<BlockPos> stands = new ArrayList<>();
        if (!target.equals(chest) && isInWater(root)) {
            int around = (int) REACH_OVER_WATER;
            for (BlockPos pos : BlockPos.withinManhattan(root, around, 0, around)) {
                BlockPos bank = Footing.inColumn(level, pos.immutable(), 1, 0);
                if (bank != null && isInReachFrom(bank, root)) {
                    stands.add(bank);
                }
            }
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos stand = Footing.inColumn(level, root.relative(side), 1, 1);
            if (stand != null) {
                stands.add(stand);
            }
        }
        if (Footing.canStand(level, root)) {
            stands.add(root);
        }
        BlockPos here = npc.blockPosition();
        stands.sort(Comparator.comparingDouble(here::distSqr));
        return stands;
    }

    private static boolean isInReachFrom(BlockPos stand, BlockPos crop) {
        double dx = stand.getX() - crop.getX();
        double dz = stand.getZ() - crop.getZ();
        return dx * dx + dz * dz <= (REACH_OVER_WATER - 0.5) * (REACH_OVER_WATER - 0.5);
    }

    @Override
    public int work(BlockPos target, long now) {
        if (target.equals(chest)) {
            visitChest(now);
            return WorkChests.LID_OPEN_TICKS + 8;
        }
        this.target = null;
        crops.remove(target);
        BlockState state = level.getBlockState(target);
        if (state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state)) {
            reap(target, state, crop);
        } else {
            int left = GROWN_PER_SWING;
            for (BlockPos pos : BlockPos.withinManhattan(target, 2, 1, 2)) { // the target itself comes first
                if (left > 0 && grow(level, pos.immutable())) {
                    level.levelEvent(LevelEvent.PARTICLES_AND_SOUND_PLANT_GROWTH, pos, 0);
                    crops.remove(pos);
                    left--;
                }
            }
        }
        return swingPause;
    }

    static boolean grow(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        boolean young = state.getBlock() instanceof CropBlock crop
                ? !crop.isMaxAge(state) && crop.isValidBonemealTarget(level, pos, state, false) : canGrow(level, pos, state);
        if (young) {
            ((BonemealableBlock) state.getBlock()).performBonemeal(level, level.random, pos, state);
        }
        return young;
    }

    /** Rice says that it can grow also below a ceiling, where nothing happens. */
    private static boolean canGrow(ServerLevel level, BlockPos pos, BlockState state) {
        return isOtherPlant(level, state) && ((BonemealableBlock) state.getBlock()).isValidBonemealTarget(level, pos, state, false)
                && !level.getBlockState(pos.above()).isCollisionShapeFullBlock(level, pos.above());
    }

    private void reap(BlockPos pos, BlockState state, CropBlock crop) {
        List<ItemStack> yield = Block.getDrops(state, level, pos, null, npc, npc.getMainHandItem());
        level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(state));
        level.setBlock(pos, sownAgain(state, crop), Block.UPDATE_ALL);
        ItemStack seed = crop.getCloneItemStack(level, pos, state);
        for (ItemStack stack : yield) {
            if (stack.is(seed.getItem()) && !WorkBlocks.is(level, state, WorkBlocks.FARMER_PICKS)) {
                stack.shrink(1); // goes back into the ground
                break;
            }
        }
        for (ItemStack stack : yield) {
            // Put away at once, so that nothing is lost if the NPC never gets to the chest.
            BlockPos storage = chests.store(stack, pos);
            if (storage != null) {
                chest = storage;
            }
        }
        if (chest != null) {
            cut++;
        }
    }

    /** The youngest crop. What has nothing to do with its age stays, such as the rope that it climbs. */
    private static BlockState sownAgain(BlockState ripe, CropBlock crop) {
        BlockState young = crop.getStateForAge(0);
        BlockState grown = crop.getStateForAge(crop.getMaxAge());
        for (Property<?> property : ripe.getProperties()) {
            if (young.hasProperty(property) && grown.hasProperty(property)
                    && young.getValue(property).equals(grown.getValue(property))) {
                young = withValueOf(ripe, young, property);
            }
        }
        return young;
    }

    private static <T extends Comparable<T>> BlockState withValueOf(BlockState from, BlockState to, Property<T> property) {
        return to.setValue(property, from.getValue(property));
    }

    private void visitChest(long now) {
        cut = 0;
        if (chests.isChest(chest)) {
            chests.openLid(chest, now);
        } else {
            chest = null;
        }
    }

    @Override
    public void workInPlace(int ticks, long now) {
        growAround(level, npc.blockPosition(), job.getWorkRadiusBlocks());
    }

    /** The server may allow less than the file of the NPC asks for. */
    private static double radius(double wanted) { return Math.min(wanted, ServerSettings.FARMER_MAX_RADIUS.get()); }

    /** What a farmer that stands still does: bone meal for a few crops around it. */
    static void growAround(ServerLevel level, BlockPos base, double radius) {
        int bound = (int) Math.ceil(radius(radius));
        int grown = 0;
        for (int dx = -bound; dx <= bound; dx++) {
            for (int dz = -bound; dz <= bound; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    if (grow(level, base.offset(dx, dy, dz)) && ++grown >= GROWN_PER_SWING) {
                        return;
                    }
                }
            }
        }
    }

    @Override
    public BlockPos restingPlace(BlockPos post) {
        return post;
    }

    @Override
    public void close() {
        chests.closeLid();
    }
}
