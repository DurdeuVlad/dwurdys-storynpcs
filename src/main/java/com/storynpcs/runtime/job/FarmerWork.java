package com.storynpcs.runtime.job;

import com.storynpcs.config.ServerSettings;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AbstractChestBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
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
    private static final int LID_OPEN_TICKS = 12;

    private final StoryNpcEntity npc;
    private final ServerLevel level;
    private final Supplier<BlockPos> middle;
    private final com.storynpcs.domain.job.JobConfig job;
    private final boolean harvest;
    private final int swingPause;

    /** Crops that the farmer has not been to in this round. Without rounds it would never leave the first one. */
    private final List<BlockPos> crops = new ArrayList<>();
    private final List<BlockPos> chests = new ArrayList<>();
    private long listedAt = Long.MIN_VALUE / 2;
    private long nextLookAt;
    private BlockPos target;
    /** Cut since the last walk to the chest. */
    private int cut;
    /** The chest that took the last harvest. */
    private BlockPos chest;
    private BlockPos openLid;
    private long closeLidAt;

    FarmerWork(StoryNpcEntity npc, ServerLevel level, com.storynpcs.domain.job.JobConfig job,
               Supplier<BlockPos> middle) {
        this.npc = npc;
        this.level = level;
        this.middle = middle;
        this.job = job;
        this.harvest = job.isFarmHarvest();
        this.swingPause = Math.max(8, job.getTickPeriod());
    }

    @Override
    @Nullable
    public BlockPos next(long now) {
        if (openLid != null && now >= closeLidAt) {
            closeLid();
        }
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
            if (state.getBlock() instanceof CropBlock) {
                crops.add(pos.immutable());
            } else if (harvest && isStorage(state)) {
                chests.add(pos.immutable());
            }
        }
        crops.removeIf(pos -> !needsWork(pos));
    }

    /** Chests, trapped chests and barrels, but no furnace, hopper or ender chest. */
    private static boolean isStorage(BlockState state) {
        return (state.getBlock() instanceof AbstractChestBlock<?> || state.getBlock() instanceof BarrelBlock)
                && !(state.getBlock() instanceof net.minecraft.world.level.block.EnderChestBlock);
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
            return false;
        }
        return crop.isMaxAge(state) ? harvest && hasRoomForHarvest() : crop.isValidBonemealTarget(level, pos, state, false);
    }

    /** With full chests the crops stay on the field. Without any chest the harvest is dropped. */
    private boolean hasRoomForHarvest() {
        return chests.isEmpty() || chests.stream().anyMatch(this::hasRoom);
    }

    private boolean hasRoom(BlockPos pos) {
        Container container = storage(pos);
        if (container != null) {
            for (int slot = 0; slot < container.getContainerSize(); slot++) {
                if (container.getItem(slot).isEmpty()) {
                    return true;
                }
            }
        }
        return false;
    }

    @Nullable
    private Container storage(BlockPos pos) {
        return level.isLoaded(pos) && isStorage(level.getBlockState(pos))
                ? HopperBlockEntity.getContainerAt(level, pos) : null;
    }

    @Override
    public long place(BlockPos target) {
        return target.asLong();
    }

    @Override
    public boolean isInReach(BlockPos target) {
        double dx = npc.getX() - target.getX() - 0.5;
        double dz = npc.getZ() - target.getZ() - 0.5;
        return dx * dx + dz * dz <= 2.0 * 2.0 && Math.abs(npc.getY() - target.getY()) <= 2.0;
    }

    @Override
    public List<BlockPos> standsFor(BlockPos target) {
        List<BlockPos> stands = new ArrayList<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos stand = Footing.inColumn(level, target.relative(side), 1, 1);
            if (stand != null) {
                stands.add(stand);
            }
        }
        if (Footing.canStand(level, target)) {
            stands.add(target);
        }
        BlockPos here = npc.blockPosition();
        stands.sort(Comparator.comparingDouble(here::distSqr));
        return stands;
    }

    @Override
    public int work(BlockPos target, long now) {
        if (target.equals(chest)) {
            visitChest(now);
            return LID_OPEN_TICKS + 8;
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
        if (state.getBlock() instanceof CropBlock crop && !crop.isMaxAge(state)
                && crop.isValidBonemealTarget(level, pos, state, false)) {
            crop.performBonemeal(level, level.random, pos, state);
            return true;
        }
        return false;
    }

    private void reap(BlockPos pos, BlockState state, CropBlock crop) {
        List<ItemStack> yield = Block.getDrops(state, level, pos, null, npc, npc.getMainHandItem());
        level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(state));
        level.setBlock(pos, crop.getStateForAge(0), Block.UPDATE_ALL);
        for (ItemStack stack : yield) {
            if (stack.is(crop.asItem())) {
                stack.shrink(1); // goes back into the ground
                break;
            }
        }
        for (ItemStack stack : yield) {
            // Put away at once, so that nothing is lost if the NPC never gets to the chest.
            ItemStack rest = stack;
            for (BlockPos storage : chests) {
                Container container = rest.isEmpty() ? null : storage(storage);
                if (container != null) {
                    int before = rest.getCount();
                    rest = HopperBlockEntity.addItem(null, container, rest, null);
                    if (rest.getCount() < before) {
                        chest = storage;
                    }
                }
            }
            if (!rest.isEmpty()) {
                Block.popResource(level, pos, rest);
            }
        }
        if (chest != null) {
            cut++;
        }
    }

    private void visitChest(long now) {
        cut = 0;
        BlockState state = level.getBlockState(chest);
        if (!isStorage(state)) {
            chest = null;
            return;
        }
        closeLid();
        boolean barrel = state.getBlock() instanceof BarrelBlock;
        level.playSound(null, chest, barrel ? SoundEvents.BARREL_OPEN : SoundEvents.CHEST_OPEN,
                SoundSource.BLOCKS, 0.5F, 1.0F);
        openLid = chest;
        closeLidAt = now + LID_OPEN_TICKS;
        moveLid(openLid, 1);
    }

    private void closeLid() {
        if (openLid == null) {
            return;
        }
        BlockPos lid = openLid;
        openLid = null;
        if (level.isLoaded(lid) && ChestBlockEntity.getOpenCount(level, lid) == 0) {
            moveLid(lid, 0);
            level.playSound(null, lid, level.getBlockState(lid).getBlock() instanceof BarrelBlock
                    ? SoundEvents.BARREL_CLOSE : SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 0.5F, 1.0F);
        }
    }

    /** What clients see when a player opens the chest; {@code 1} is the lid event of chests. */
    private void moveLid(BlockPos pos, int openers) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock) {
            level.blockEvent(pos, state.getBlock(), 1, openers);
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
        closeLid();
    }
}
