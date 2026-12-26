package com.storynpcs.domain.schematic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * The order in which somebody who walks puts up a building. It goes around the
 * house from place to place and finishes a piece of wall at each, a few layers
 * high, together with the floor behind it; then the next lap goes on top.
 * Blocks that need another block to hold on to come at the end of a lap.
 */
public final class HandBuildOrder {

    /** Length of the piece of wall that is finished from one place. */
    static final int PIECE = 4;
    /** Layers per lap. */
    static final int LAYERS = 3;
    /** How deep into the building an NPC works from the outside. */
    public static final int FROM_OUTSIDE = 6;

    /** The box around all blocks of the building, as local offsets, both ends included. */
    public record Bounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {

        /** 1 for a block on the outside of the building, more for every step further in, 0 or less outside. */
        public int depth(int x, int z) {
            return Math.min(Math.min(x - minX, maxX - x), Math.min(z - minZ, maxZ - z)) + 1;
        }

        /**
         * Number of the place, counted once around the outside from the corner with the lowest
         * coordinates; places in the middle of a large building come after those.
         */
        private int spot(int x, int z) {
            int width = (maxX - minX) / PIECE + 1;
            int length = (maxZ - minZ) / PIECE + 1;
            int px = (x - minX) / PIECE;
            int pz = (z - minZ) / PIECE;
            int depth = depth(x, z);
            if (depth > FROM_OUTSIDE) {
                return 2 * (width + length) + pz * width + (pz % 2 == 0 ? px : width - 1 - px);
            }
            if (z - minZ + 1 == depth) {
                return px;
            }
            if (maxX - x + 1 == depth) {
                return width + pz;
            }
            if (maxZ - z + 1 == depth) {
                return width + length + width - 1 - px;
            }
            return 2 * width + length + length - 1 - pz;
        }
    }

    private HandBuildOrder() {}

    /** @throws IllegalArgumentException if there is nothing to build */
    public static Bounds bounds(List<BuildPlan.Placement> cells) {
        if (cells.isEmpty()) {
            throw new IllegalArgumentException("nothing to build");
        }
        int minX = Integer.MAX_VALUE, minY = minX, minZ = minX;
        int maxX = Integer.MIN_VALUE, maxY = maxX, maxZ = maxX;
        for (var cell : cells) {
            minX = Math.min(minX, cell.dx());
            minY = Math.min(minY, cell.dy());
            minZ = Math.min(minZ, cell.dz());
            maxX = Math.max(maxX, cell.dx());
            maxY = Math.max(maxY, cell.dy());
            maxZ = Math.max(maxZ, cell.dz());
        }
        return new Bounds(minX, minY, minZ, maxX, maxY, maxZ);
    }

    /** @param late whether a block needs others around it before it holds, like a torch */
    public static List<BuildPlan.Placement> of(List<BuildPlan.Placement> cells, Predicate<BuildPlan.Placement> late) {
        if (cells.isEmpty()) {
            return List.of();
        }
        Bounds box = bounds(cells);
        record Step(BuildPlan.Placement cell, int lap, boolean late, int spot) {}
        List<Step> steps = new ArrayList<>(cells.size());
        for (var cell : cells) {
            steps.add(new Step(cell, (cell.dy() - box.minY()) / LAYERS, late.test(cell), box.spot(cell.dx(), cell.dz())));
        }
        // A stable sort: what is left keeps the order of the schematic.
        steps.sort(Comparator.comparingInt(Step::lap)
                .thenComparing(Step::late)
                .thenComparingInt(Step::spot)
                .thenComparingInt(step -> step.cell().dy()));
        return steps.stream().map(Step::cell).toList();
    }

    /** Blocks that are placed from the same place in the same lap have the same number. */
    public static long place(BuildPlan.Placement cell, Bounds box) {
        return ((long) (cell.dy() - box.minY()) / LAYERS << 32) | box.spot(cell.dx(), cell.dz());
    }
}
