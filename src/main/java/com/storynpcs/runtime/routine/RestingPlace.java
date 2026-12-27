package com.storynpcs.runtime.routine;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.routine.Activity;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.runtime.site.SiteSight;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * Where an NPC stays in one part of its day. An NPC that belongs to a look of a site uses the chairs and beds
 * of that look.
 *
 * @param block the seat or the head of the bed; null for a spot on the ground
 */
record RestingPlace(Vec3 at, float yaw, @Nullable BlockPos block) {

    /** Chairs and benches of other mods; stairs count without it. */
    static final TagKey<Block> SEATS = TagKey.create(Registries.BLOCK,
            new ResourceLocation(StoryNpcs.MOD_ID, "seats"));
    /** Whoever sits on a stair keeps off its back. */
    private static final double OFF_THE_BACK = 0.15;
    private static final int HEIGHT = 2;
    private static final int GROUND = 3;

    /** Free seats or beds near a place, the nearest first. */
    static @Nullable RestingPlace find(StoryNpcEntity npc, Activity activity, Vec3 place, @Nullable Float yaw, int radius,
                                       Predicate<BlockPos> isTaken) {
        BlockGetter level = SiteSight.blocks(npc);
        BlockPos middle = BlockPos.containing(place);
        List<BlockPos> near = new ArrayList<>();
        int height = Math.min(HEIGHT, radius);
        for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-radius, -height, -radius), middle.offset(radius, height, radius))) {
            BlockState state = level.getBlockState(pos);
            boolean fits = activity == Activity.SLEEP ? isBed(state)
                    : isSeat(level, pos, state) || pos.equals(middle) && isLowSlab(state);
            if (fits) near.add(pos.immutable());
        }
        near.sort(Comparator.comparingDouble(pos -> pos.distToCenterSqr(place)));
        for (BlockPos pos : near) {
            if (isTaken.test(pos) || !isFree(npc, pos)) continue;
            return at(npc, activity, pos, pos.equals(middle) ? yaw : null);
        }
        return null;
    }

    /** Room on the ground near a place, for whoever finds no seat; the place itself when nothing is better. */
    static RestingPlace onGround(StoryNpcEntity npc, RestingPlace wanted, Predicate<BlockPos> isTaken) {
        BlockPos middle = wanted.pos();
        if (!isTaken.test(middle) && nobodyAt(npc, middle) && hasRoom(npc, wanted.at())) return wanted;
        List<BlockPos> near = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-GROUND, -1, -GROUND), middle.offset(GROUND, 1, GROUND))) {
            near.add(pos.immutable());
        }
        near.sort(Comparator.comparingDouble(pos -> pos.distToCenterSqr(wanted.at())));
        for (BlockPos pos : near) {
            if (!isTaken.test(pos) && canStand(npc, pos) && nobodyAt(npc, pos) && !isFurniture(npc, pos.below(), middle)) {
                return new RestingPlace(Vec3.atBottomCenterOf(pos), wanted.yaw(), null);
            }
        }
        return wanted;
    }

    /** Nobody stands on a chair or a bed: somebody may be on the way to it. */
    private static boolean isFurniture(StoryNpcEntity npc, BlockPos pos, BlockPos middle) {
        BlockGetter level = SiteSight.blocks(npc);
        BlockState state = level.getBlockState(pos);
        return state.is(BlockTags.BEDS) || isSeat(level, pos, state) || pos.equals(middle) && isLowSlab(state);
    }

    /** The block it takes, on the ground too. */
    BlockPos pos() { return block != null ? block : BlockPos.containing(at); }

    static RestingPlace at(StoryNpcEntity npc, Activity activity, BlockPos pos, @Nullable Float yaw) {
        BlockGetter level = SiteSight.blocks(npc);
        BlockState state = level.getBlockState(pos);
        if (activity == Activity.SLEEP) {
            return new RestingPlace(new Vec3(pos.getX() + 0.5, pos.getY() + 0.6875, pos.getZ() + 0.5),
                    state.getValue(BedBlock.FACING).getOpposite().toYRot(), pos);
        }
        Vec3 middle = new Vec3(pos.getX() + 0.5, pos.getY() + top(state, level, pos), pos.getZ() + 0.5);
        if (state.getBlock() instanceof StairBlock) {
            Direction front = state.getValue(StairBlock.FACING).getOpposite();
            return new RestingPlace(middle.add(front.getStepX() * OFF_THE_BACK, 0, front.getStepZ() * OFF_THE_BACK),
                    front.toYRot(), pos);
        }
        float facing = state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? state.getValue(BlockStateProperties.HORIZONTAL_FACING).toYRot() : yaw != null ? yaw : npc.getYRot();
        return new RestingPlace(middle, facing, pos);
    }

    /** How high the seat is: what is in the middle of the block, but not the back of the chair. */
    private static double top(BlockState state, BlockGetter level, BlockPos pos) {
        if (state.getBlock() instanceof StairBlock) return 0.5;
        double top = 0;
        for (AABB box : state.getCollisionShape(level, pos).toAabbs()) {
            if (box.minX <= 0.5 && box.maxX >= 0.5 && box.minZ <= 0.5 && box.maxZ >= 0.5 && box.maxY <= 1) {
                top = Math.max(top, box.maxY);
            }
        }
        return top;
    }

    /** Whether the seat or the bed is still there. */
    boolean isStillThere(StoryNpcEntity npc, Activity activity) {
        if (block == null) return true;
        BlockGetter level = SiteSight.blocks(npc);
        BlockState state = level.getBlockState(block);
        return activity == Activity.SLEEP ? isBed(state) : isSeat(level, block, state) || isLowSlab(state);
    }

    static boolean isBed(BlockState state) {
        return state.is(BlockTags.BEDS) && state.getBlock() instanceof BedBlock
                && state.getValue(BedBlock.PART) == BedPart.HEAD;
    }

    private static boolean isSeat(BlockGetter level, BlockPos pos, BlockState state) {
        if (state.is(SEATS)) return true;
        return state.getBlock() instanceof StairBlock && state.getValue(StairBlock.HALF) == Half.BOTTOM
                && !isStaircase(level, pos, state);
    }

    private static boolean isLowSlab(BlockState state) {
        return state.getBlock() instanceof SlabBlock && state.getValue(SlabBlock.TYPE) == SlabType.BOTTOM;
    }

    /** Stairs that go on up or down are there to be walked on, or are a roof. */
    private static boolean isStaircase(BlockGetter level, BlockPos pos, BlockState state) {
        Direction up = state.getValue(StairBlock.FACING);
        return isStair(level, pos.relative(up).above(), up) || isStair(level, pos.relative(up.getOpposite()).below(), up);
    }

    private static boolean isStair(BlockGetter level, BlockPos pos, Direction facing) {
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof StairBlock && state.getValue(StairBlock.FACING) == facing;
    }

    /** Room for the head, nobody on it, and no player who sleeps in the bed. */
    private static boolean isFree(StoryNpcEntity npc, BlockPos pos) {
        BlockGetter level = SiteSight.blocks(npc);
        BlockState state = level.getBlockState(pos);
        if (isBed(state) && state.getValue(BedBlock.OCCUPIED)
                && !npc.getSleepingPos().filter(pos::equals).isPresent()) return false;
        if (!level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()) return false;
        return nobodyAt(npc, pos);
    }

    private static boolean nobodyAt(StoryNpcEntity npc, BlockPos pos) {
        return npc.level().getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(-0.2, 0.3, -0.2),
                one -> one != npc && one.isAlive() && !one.isSpectator()).isEmpty();
    }

    /** Where the NPC can stand beside a seat or a bed, the nearest to it first; for the ground the spot itself. */
    List<Vec3> approaches(StoryNpcEntity npc) {
        if (block == null) return List.of(at);
        List<BlockPos> around = new ArrayList<>();
        BlockGetter level = SiteSight.blocks(npc);
        for (BlockPos pos : beside(level)) {
            if (canStand(npc, pos)) around.add(pos);
        }
        around.sort(Comparator.comparingDouble(pos -> pos.distToCenterSqr(npc.position())));
        return around.stream().map(Vec3::atBottomCenterOf).toList();
    }

    private List<BlockPos> beside(BlockGetter level) {
        List<BlockPos> middles = new ArrayList<>(List.of(block));
        BlockState state = level.getBlockState(block);
        if (state.getBlock() instanceof BedBlock) middles.add(block.relative(state.getValue(BedBlock.FACING).getOpposite()));
        List<BlockPos> around = new ArrayList<>();
        for (BlockPos middle : middles) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                for (int up : new int[] {0, -1, 1}) {
                    BlockPos pos = middle.relative(side).above(up);
                    if (!middles.contains(pos) && !around.contains(pos)) around.add(pos);
                }
            }
        }
        return around;
    }

    static boolean canStand(StoryNpcEntity npc, BlockPos pos) {
        BlockGetter level = SiteSight.blocks(npc);
        var ground = level.getBlockState(pos.below()).getCollisionShape(level, pos.below());
        return !ground.isEmpty() && ground.max(Direction.Axis.Y) <= 1 && level.getFluidState(pos).isEmpty()
                && hasRoom(npc, Vec3.atBottomCenterOf(pos));
    }

    private static boolean hasRoom(StoryNpcEntity npc, Vec3 at) {
        double half = Math.min(0.45, npc.getBbWidth() / 2);
        for (var shape : npc.level().getBlockCollisions(npc, new AABB(at.x - half, at.y + 0.01, at.z - half, at.x + half,
                at.y + Math.max(0.5, npc.getBbHeight()), at.z + half))) {
            if (!shape.isEmpty()) return false;
        }
        return true;
    }
}
