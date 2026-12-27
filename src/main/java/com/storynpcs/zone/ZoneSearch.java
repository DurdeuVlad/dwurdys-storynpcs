package com.storynpcs.zone;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Looks for flat, dry land by asking the world generator, so that no chunk has to be made for it.
 * What players have built is not seen here; placing looks again at the real blocks.
 */
final class ZoneSearch {

    private static final int STEP = 48;
    private static final int RINGS = 42; // about 2000 blocks
    private static final int SAMPLES = 7;
    private static final int GOOD_SPREAD = 4;
    /** The land itself is often a few blocks rougher than the look from afar, and 12 is too hilly to build on. */
    private static final int USABLE_SPREAD = 8;
    /** Better than nothing, after looking everywhere. */
    private static final int LAST_SPREAD = 10;
    /** So far from their middle do villages of the game reach. */
    private static final int VILLAGE_REACH = 80;

    /** @param feet where people would arrive */
    record Spot(BlockPos feet, int spread) {}

    private ZoneSearch() {}

    /** May take seconds; not for the server thread. */
    static Optional<Spot> find(ServerLevel level, ZoneFile zone, BlockPos from, List<ZoneFrame> taken) {
        int width = zone.blocks().width(), length = zone.blocks().length(), blend = zone.manifest().blend();
        Spot best = null;
        for (int ring = 0; ring <= RINGS; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                int side = Math.abs(dx) == ring ? 1 : 2 * ring; // only the edge of the square is new
                for (int dz = -ring; dz <= ring; dz += Math.max(1, side)) {
                    BlockPos corner = new BlockPos(from.getX() + dx * STEP - width / 2, 0,
                            from.getZ() + dz * STEP - length / 2);
                    Spot spot = look(level, zone, corner, width, length, blend, taken);
                    if (spot == null) continue;
                    if (spot.spread() <= GOOD_SPREAD) return Optional.of(spot);
                    if (best == null || spot.spread() < best.spread()) best = spot;
                }
            }
            // Rather a slope nearby than a plain a long walk away.
            if (best != null && best.spread() <= USABLE_SPREAD && ring >= RINGS / 3) return Optional.of(best);
        }
        return Optional.ofNullable(best).filter(spot -> spot.spread() <= LAST_SPREAD);
    }

    private static Spot look(ServerLevel level, ZoneFile zone, BlockPos corner, int width, int length, int blend,
                             List<ZoneFrame> taken) {
        ZoneFrame frame = new ZoneFrame(corner, 0, width, zone.blocks().height(), length);
        BlockPos end = frame.end();
        var border = level.getWorldBorder();
        if (!border.isWithinBounds(corner) || !border.isWithinBounds(end)) return null;
        for (ZoneFrame other : taken) {
            if (corner.getX() - blend <= other.end().getX() && other.corner().getX() <= end.getX() + blend
                    && corner.getZ() - blend <= other.end().getZ() && other.corner().getZ() <= end.getZ() + blend) return null;
        }
        var chunks = level.getChunkSource();
        int[] heights = new int[SAMPLES * SAMPLES];
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int i = 0; i < heights.length; i++) {
            // Far apart first: most places are ruled out by the first few looks.
            int at = i * 17 % heights.length;
            int x = corner.getX() - blend + (width + 2 * blend) * (at % SAMPLES) / (SAMPLES - 1);
            int z = corner.getZ() - blend + (length + 2 * blend) * (at / SAMPLES) / (SAMPLES - 1);
            int top = chunks.getGenerator().getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, chunks.randomState()) - 1;
            if (top < level.getSeaLevel() && level.dimensionType().natural() && !level.isFlat()) return null;
            if (top <= level.getMinBuildHeight()) return null;
            heights[i] = top;
            low = Math.min(low, top);
            high = Math.max(high, top);
            if (high - low > 2 * LAST_SPREAD) return null;
        }
        if (isAtVillage(level, corner.getX() - blend, corner.getZ() - blend, end.getX() + blend, end.getZ() + blend)) {
            return null;
        }
        Arrays.sort(heights);
        int few = heights.length / 20;
        ZoneFrame there = frame.onGround(level, heights[heights.length / 2], zone.manifest().ground());
        ZoneManifest.Spot arrival = zone.manifest().arrival();
        return new Spot(BlockPos.containing(there.point(arrival.x(), arrival.y(), arrival.z())),
                heights[heights.length - 1 - few] - heights[few]);
    }

    /** Villages of the game like flat, dry land as well, and nobody wants one cut in half. */
    private static boolean isAtVillage(ServerLevel level, int fromX, int fromZ, int toX, int toZ) {
        var villages = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getTag(StructureTags.VILLAGE);
        if (villages.isEmpty() || !level.getServer().getWorldData().worldGenOptions().generateStructures()) return false;
        var state = level.getChunkSource().getGeneratorState();
        for (Holder<Structure> village : villages.get()) {
            for (var placement : state.getPlacementsForStructure(village)) {
                for (int x = fromX - VILLAGE_REACH >> 4; x <= toX + VILLAGE_REACH >> 4; x++) {
                    for (int z = fromZ - VILLAGE_REACH >> 4; z <= toZ + VILLAGE_REACH >> 4; z++) {
                        if (placement.isStructureChunk(state, x, z) && mayGrow(level, village.value(), x, z)) return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * The game picks the spot whose biome counts by the first house. So near the edge of a biome one spot says
     * little: any fitting biome in or right beside the chunk, at the height of the ground, is enough to stay away.
     */
    private static boolean mayGrow(ServerLevel level, Structure village, int chunkX, int chunkZ) {
        var chunks = level.getChunkSource();
        var generator = chunks.getGenerator();
        int ground = generator.getBaseHeight((chunkX << 4) + 8, (chunkZ << 4) + 8, Heightmap.Types.WORLD_SURFACE_WG,
                level, chunks.randomState()) >> 2;
        for (int x = (chunkX << 2) - 1; x <= (chunkX << 2) + 4; x++) {
            for (int z = (chunkZ << 2) - 1; z <= (chunkZ << 2) + 4; z++) {
                for (int y = ground - 1; y <= ground + 1; y++) {
                    if (village.biomes().contains(
                            generator.getBiomeSource().getNoiseBiome(x, y, z, chunks.randomState().sampler()))) return true;
                }
            }
        }
        return false;
    }
}
