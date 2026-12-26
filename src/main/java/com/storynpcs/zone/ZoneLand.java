package com.storynpcs.zone;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The land that a zone is going to stand on: what is there, and how it is made to meet the zone. */
final class ZoneLand {

    /** Trees that reach into the zone are cut down this far outside of it. */
    static final int TREE_REACH = 10;
    /** How deep a hollow under the zone is filled. */
    private static final int MAX_FOUNDATION = 64;
    /** As far as leaves live from their log. */
    private static final int LEAF_REACH = 6;
    /** This near to water the land does not sink below it. */
    private static final int SHORE = 3;
    private static final int MAX_TREE_BLOCKS = 60_000;

    /** One column. {@code water} is the top of the water over it, or below the world when it is dry. */
    record Surface(int y, int water) {}

    /**
     * What an owner should know before anything is built.
     *
     * @param ground     the layer that most of the land has at the top
     * @param spread     blocks between low and high land, without the few highest and lowest places
     * @param wet        percent of the land under water
     * @param containers chests and the like that would be lost with what is in them
     */
    record Survey(int ground, int spread, int wet, int containers) {}

    private final ServerLevel level;
    private final ZoneFrame frame;
    private final int blend;
    private final Map<Long, Surface> surfaces = new HashMap<>();

    ZoneLand(ServerLevel level, ZoneFrame frame, int blend) {
        this.level = level;
        this.frame = frame;
        this.blend = blend;
    }

    // ---- looking ----

    private static boolean isTree(BlockState state) {
        return state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES) || state.is(Blocks.BEE_NEST)
                || state.is(Blocks.MUSHROOM_STEM) || state.is(Blocks.RED_MUSHROOM_BLOCK)
                || state.is(Blocks.BROWN_MUSHROOM_BLOCK) || state.is(Blocks.BAMBOO);
    }

    private static boolean isLand(BlockState state) {
        return state.blocksMotion() && state.getFluidState().isEmpty() && !isTree(state);
    }

    /** The top of the land itself, without trees, plants and water. */
    Surface surface(int x, int z) {
        return surfaces.computeIfAbsent(BlockPos.asLong(x, 0, z), key -> {
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x,
                    level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
            int water = Integer.MIN_VALUE;
            while (pos.getY() > level.getMinBuildHeight()) {
                BlockState state = level.getBlockState(pos);
                if (isLand(state)) break;
                if (water == Integer.MIN_VALUE && !state.getFluidState().isEmpty()) water = pos.getY();
                pos.move(Direction.DOWN);
            }
            return new Surface(pos.getY(), water);
        });
    }

    Survey survey() {
        BlockPos from = frame.corner(), to = frame.end();
        int[] heights = new int[frame.sizeX() * frame.sizeZ()];
        int at = 0, wet = 0;
        for (int x = from.getX(); x <= to.getX(); x++) {
            for (int z = from.getZ(); z <= to.getZ(); z++) {
                Surface surface = surface(x, z);
                heights[at++] = surface.y();
                if (surface.water() > surface.y()) wet++;
            }
        }
        Arrays.sort(heights);
        int few = heights.length / 20;
        int containers = 0;
        for (int x = from.getX() >> 4; x <= to.getX() >> 4; x++) {
            for (int z = from.getZ() >> 4; z <= to.getZ() >> 4; z++) {
                for (var entity : level.getChunk(x, z).getBlockEntities().values()) {
                    BlockPos pos = entity.getBlockPos();
                    if (entity instanceof Container chest && frame.contains(pos.getX(), pos.getZ())
                            && pos.getY() >= from.getY() && pos.getY() <= to.getY() && isSomebodys(chest, pos)) containers++;
                }
            }
        }
        return new Survey(heights[heights.length / 2], heights[heights.length - 1 - few] - heights[few],
                100 * wet / heights.length, containers);
    }

    /** A chest of a ruin that nobody has opened yet is no loss, but those in a village say that one stands here. */
    private boolean isSomebodys(Container chest, BlockPos pos) {
        if (chest instanceof RandomizableContainer found && found.getLootTable() != null) {
            return level.structureManager().getStructureWithPieceAt(pos, StructureTags.VILLAGE).isValid();
        }
        return !chest.isEmpty();
    }

    // ---- making it fit ----

    /**
     * Fills the ground under the zone, clears what is above it and lets the land around it rise or
     * fall towards it. To be called for each column of the zone and of the ring around it.
     *
     * @param ground the height of the land inside the zone
     * @param solid  whether the zone has a block of its own at the bottom of this column
     */
    void fit(BlockChanges changes, int x, int z, int ground, boolean solid) {
        double away = frame.distanceOutside(x, z);
        if (away == 0) {
            if (solid) fillBelow(changes, x, z);
            clearAbove(changes, x, z);
        } else if (away <= blend) {
            slope(changes, x, z, away, ground);
        }
    }

    private void fillBelow(BlockChanges changes, int x, int z) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, frame.corner().getY() - 1, z);
        for (int i = 0; i < MAX_FOUNDATION && pos.getY() >= level.getMinBuildHeight(); i++, pos.move(Direction.DOWN)) {
            BlockState state = level.getBlockState(pos);
            if (isLand(state)) return;
            changes.put(pos, Blocks.DIRT.defaultBlockState());
        }
    }

    /** Only where a hill or a tree is higher than the zone; a bridge far above stays. */
    private void clearAbove(BlockChanges changes, int x, int z) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, frame.end().getY() + 1, z);
        while (pos.getY() < level.getMaxBuildHeight() && !level.getBlockState(pos).isAir()) {
            changes.put(pos, Blocks.AIR.defaultBlockState());
            pos.move(Direction.UP);
        }
    }

    private void slope(BlockChanges changes, int x, int z, double away, int ground) {
        Surface surface = surface(x, z);
        double part = away / (blend + 1.0);
        double smooth = part * part * (3 - 2 * part);
        int wanted = (int) Math.round(ground + (surface.y() - ground) * smooth);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, surface.y(), z);
        BlockState top = level.getBlockState(pos);
        if (wanted > surface.y()) {
            if (surface.water() > surface.y()) {
                if (wanted <= surface.water()) return; // the shore stays a shore
                top = Blocks.GRASS_BLOCK.defaultBlockState();
            }
            BlockState plant = plantOn(x, surface.y() + 1, z);
            for (int y = surface.y(); y < wanted; y++) changes.put(pos.setY(y), under(top));
            changes.put(pos.setY(wanted), top);
            changes.put(pos.setY(wanted + 1), plant);
        } else if (wanted < surface.y()) {
            // Land that keeps water back stays as high as the water.
            wanted = Math.min(surface.y(), Math.max(wanted, waterNear(x, z)));
            if (wanted == surface.y() || surface.water() > surface.y()) return;
            BlockState plant = plantOn(x, surface.y() + 1, z);
            for (int y = surface.y() + 1; y < level.getMaxBuildHeight(); y++) {
                if (level.getBlockState(pos.setY(y)).isAir()) break;
                changes.put(pos, Blocks.AIR.defaultBlockState());
            }
            for (int y = wanted + 1; y <= surface.y(); y++) changes.put(pos.setY(y), Blocks.AIR.defaultBlockState());
            // A cave right below the new surface would open up.
            for (int y = wanted; y > wanted - 2; y--) {
                if (y == wanted || !isLand(level.getBlockState(pos.setY(y)))) {
                    changes.put(pos.setY(y), y == wanted ? top : under(top));
                }
            }
            changes.put(pos.setY(wanted + 1), plant);
        }
    }

    private int waterNear(int x, int z) {
        int top = Integer.MIN_VALUE;
        for (int dx = -SHORE; dx <= SHORE; dx++) {
            for (int dz = -SHORE; dz <= SHORE; dz++) top = Math.max(top, surface(x + dx, z + dz).water());
        }
        return top;
    }

    private static BlockState under(BlockState top) {
        return top.is(BlockTags.DIRT) || top.is(Blocks.SNOW_BLOCK) ? Blocks.DIRT.defaultBlockState() : top;
    }

    /** Short grass, flowers and snow keep lying on the land when it moves. */
    private BlockState plantOn(int x, int y, int z) {
        BlockState state = level.getBlockState(new BlockPos(x, y, z));
        boolean moves = state.canBeReplaced() && state.getFluidState().isEmpty()
                && !state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF);
        return moves ? state : Blocks.AIR.defaultBlockState();
    }

    // ---- trees ----

    /** A tree of which a part has to go goes as a whole. Houses of logs stay: they have no leaves that grew. */
    void fellTrees(BlockChanges changes) {
        Set<Long> seen = new HashSet<>();
        Set<Long> felled = new HashSet<>();
        for (long place : List.copyOf(toList(changes.places()))) {
            BlockPos pos = BlockPos.of(place);
            if (seen.contains(place) || !level.getBlockState(pos).is(BlockTags.LOGS)) continue;
            List<BlockPos> trunk = trunk(pos, seen);
            if (trunk.stream().anyMatch(this::hasGrownLeaves)) trunk.forEach(log -> felled.add(log.asLong()));
        }
        if (felled.isEmpty()) return;
        Map<Long, Integer> leaves = leavesNear(felled);
        Set<Long> alive = new HashSet<>();
        ArrayDeque<long[]> next = new ArrayDeque<>();
        for (long leaf : leaves.keySet()) {
            for (Direction direction : Direction.values()) {
                BlockPos log = BlockPos.of(leaf).relative(direction);
                if (!felled.contains(log.asLong()) && level.getBlockState(log).is(BlockTags.LOGS) && alive.add(leaf)) {
                    next.add(new long[]{leaf, 1});
                }
            }
        }
        while (!next.isEmpty()) {
            long[] leaf = next.poll();
            if (leaf[1] >= LEAF_REACH) continue;
            for (Direction direction : Direction.values()) {
                long other = BlockPos.of(leaf[0]).relative(direction).asLong();
                if (leaves.containsKey(other) && alive.add(other)) next.add(new long[]{other, leaf[1] + 1});
            }
        }
        felled.forEach(log -> clear(changes, log));
        leaves.keySet().stream().filter(leaf -> !alive.contains(leaf)).forEach(leaf -> clear(changes, leaf));
    }

    private static List<Long> toList(Iterable<Long> places) {
        List<Long> list = new ArrayList<>();
        places.forEach(list::add);
        return list;
    }

    private void clear(BlockChanges changes, long place) {
        BlockPos pos = BlockPos.of(place);
        if (changes.get(pos) == null) changes.put(pos, Blocks.AIR.defaultBlockState());
        // Snow that lay on it would hang in the air.
        BlockPos above = pos.above();
        if (changes.get(above) == null && level.getBlockState(above).is(Blocks.SNOW)) {
            changes.put(above, Blocks.AIR.defaultBlockState());
        }
    }

    private boolean isNear(BlockPos pos) {
        return frame.distanceOutside(pos.getX(), pos.getZ()) <= blend + TREE_REACH;
    }

    private List<BlockPos> trunk(BlockPos start, Set<Long> seen) {
        List<BlockPos> trunk = new ArrayList<>();
        ArrayDeque<BlockPos> next = new ArrayDeque<>(List.of(start));
        seen.add(start.asLong());
        while (!next.isEmpty() && trunk.size() < MAX_TREE_BLOCKS) {
            BlockPos log = next.poll();
            trunk.add(log);
            for (BlockPos other : BlockPos.betweenClosed(log.offset(-1, -1, -1), log.offset(1, 1, 1))) {
                if (isNear(other) && level.getBlockState(other).is(BlockTags.LOGS) && seen.add(other.asLong())) {
                    next.add(other.immutable());
                }
            }
        }
        return trunk;
    }

    private static boolean isGrownLeaf(BlockState state) {
        return state.is(BlockTags.LEAVES) && state.hasProperty(LeavesBlock.PERSISTENT)
                && !state.getValue(LeavesBlock.PERSISTENT);
    }

    private boolean hasGrownLeaves(BlockPos log) {
        for (Direction direction : Direction.values()) {
            if (isGrownLeaf(level.getBlockState(log.relative(direction)))) return true;
        }
        return false;
    }

    /** Leaves that grew, with their steps from the felled logs. */
    private Map<Long, Integer> leavesNear(Set<Long> felled) {
        Map<Long, Integer> leaves = new HashMap<>();
        ArrayDeque<Long> next = new ArrayDeque<>(felled);
        while (!next.isEmpty() && leaves.size() < MAX_TREE_BLOCKS) {
            long from = next.poll();
            int steps = leaves.getOrDefault(from, 0) + 1;
            if (steps > LEAF_REACH) continue;
            for (Direction direction : Direction.values()) {
                BlockPos pos = BlockPos.of(from).relative(direction);
                if (!leaves.containsKey(pos.asLong()) && isNear(pos) && isGrownLeaf(level.getBlockState(pos))) {
                    leaves.put(pos.asLong(), steps);
                    next.add(pos.asLong());
                }
            }
        }
        return leaves;
    }
}
