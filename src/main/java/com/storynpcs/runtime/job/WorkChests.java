package com.storynpcs.runtime.job;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AbstractChestBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** The chests where a worker works: what is in them, and the lid that goes up when it comes by. */
final class WorkChests {

    static final int LID_OPEN_TICKS = 12;

    /** One stack in a chest. */
    record Slot(Container container, int index) {
        ItemStack stack() { return container.getItem(index); }

        ItemStack take(int count) {
            ItemStack taken = container.removeItem(index, count);
            container.setChanged();
            return taken;
        }
    }

    private final ServerLevel level;
    private final List<BlockPos> chests = new ArrayList<>();
    private BlockPos openLid;
    private long closeLidAt;

    WorkChests(ServerLevel level) { this.level = level; }

    void clear() { chests.clear(); }

    void add(BlockPos pos) { chests.add(pos.immutable()); }

    boolean isEmpty() { return chests.isEmpty(); }

    /** Chests, trapped chests and barrels, but no furnace, hopper or ender chest. */
    boolean isChest(BlockState state) {
        return (state.getBlock() instanceof AbstractChestBlock<?> || state.getBlock() instanceof BarrelBlock)
                && !(state.getBlock() instanceof EnderChestBlock)
                || WorkBlocks.is(level, state, WorkBlocks.STORAGE);
    }

    boolean isChest(BlockPos pos) { return level.isLoaded(pos) && isChest(level.getBlockState(pos)); }

    @Nullable
    private Container container(BlockPos pos) {
        return isChest(pos) ? HopperBlockEntity.getContainerAt(level, pos) : null;
    }

    /** Whether any of them has a free slot. */
    boolean hasRoom() { return chests.stream().anyMatch(this::hasRoom); }

    private boolean hasRoom(BlockPos pos) {
        Container container = container(pos);
        if (container != null) {
            for (int slot = 0; slot < container.getContainerSize(); slot++) {
                if (container.getItem(slot).isEmpty()) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Puts it away; what fits nowhere falls to the ground at {@code from}.
     *
     * @return the chest that took the last of it, or {@code null}
     */
    @Nullable
    BlockPos store(ItemStack stack, BlockPos from) {
        BlockPos chest = null;
        ItemStack rest = stack;
        for (BlockPos pos : chests) {
            Container container = rest.isEmpty() ? null : container(pos);
            if (container != null) {
                int before = rest.getCount();
                rest = HopperBlockEntity.addItem(null, container, rest, null);
                if (rest.getCount() < before) {
                    chest = pos;
                }
            }
        }
        if (!rest.isEmpty()) {
            Block.popResource(level, from, rest);
        }
        return chest;
    }

    /** Every stack that fits. */
    List<Slot> find(Predicate<ItemStack> wanted) {
        List<Slot> found = new ArrayList<>();
        // Both halves of a double chest show the same stacks.
        Set<ItemStack> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (BlockPos pos : chests) {
            Container container = container(pos);
            for (int slot = 0; container != null && slot < container.getContainerSize(); slot++) {
                ItemStack stack = container.getItem(slot);
                if (!stack.isEmpty() && wanted.test(stack) && seen.add(stack)) {
                    found.add(new Slot(container, slot));
                }
            }
        }
        return found;
    }

    @Nullable
    BlockPos nearest(BlockPos to) {
        BlockPos nearest = null;
        for (BlockPos pos : chests) {
            if (container(pos) != null && (nearest == null || pos.distSqr(to) < nearest.distSqr(to))) {
                nearest = pos;
            }
        }
        return nearest;
    }

    // ---- the lid ----

    void openLid(BlockPos pos, long now) {
        closeLid();
        boolean chest = level.getBlockState(pos).getBlock() instanceof AbstractChestBlock<?>;
        level.playSound(null, pos, chest ? SoundEvents.CHEST_OPEN : SoundEvents.BARREL_OPEN,
                SoundSource.BLOCKS, 0.5F, 1.0F);
        openLid = pos;
        closeLidAt = now + LID_OPEN_TICKS;
        moveLid(pos, 1);
    }

    void tick(long now) {
        if (openLid != null && now >= closeLidAt) {
            closeLid();
        }
    }

    void closeLid() {
        if (openLid == null) {
            return;
        }
        BlockPos lid = openLid;
        openLid = null;
        if (level.isLoaded(lid) && ChestBlockEntity.getOpenCount(level, lid) == 0) {
            moveLid(lid, 0);
            level.playSound(null, lid, level.getBlockState(lid).getBlock() instanceof AbstractChestBlock<?>
                    ? SoundEvents.CHEST_CLOSE : SoundEvents.BARREL_CLOSE, SoundSource.BLOCKS, 0.5F, 1.0F);
        }
    }

    /** What clients see when a player opens the chest; {@code 1} is the lid event of chests. */
    private void moveLid(BlockPos pos, int openers) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock) {
            level.blockEvent(pos, state.getBlock(), 1, openers);
        }
    }
}
