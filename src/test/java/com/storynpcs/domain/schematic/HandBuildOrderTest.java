package com.storynpcs.domain.schematic;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("The order in which a builder places blocks by hand")
class HandBuildOrderTest {

    private static List<BuildPlan.Placement> box(int width, int height, int length) {
        List<BuildPlan.Placement> cells = new ArrayList<>();
        for (int y = 0; y < height; y++) {
            for (int z = 0; z < length; z++) {
                for (int x = 0; x < width; x++) {
                    cells.add(new BuildPlan.Placement(x + 2, y, z + 2, "minecraft:stone"));
                }
            }
        }
        return cells;
    }

    @Test
    @DisplayName("places every block once, a few layers per lap")
    void everyBlockOnce() {
        var cells = box(9, 7, 7);
        var order = HandBuildOrder.of(cells, cell -> false);
        assertThat(order).containsExactlyInAnyOrderElementsOf(cells);
        assertThat(order).extracting(cell -> cell.dy() / HandBuildOrder.LAYERS).isSorted();
    }

    @Test
    @DisplayName("never places a block above one that is still missing")
    void fromTheGround() {
        Set<List<Integer>> done = new HashSet<>();
        for (var cell : HandBuildOrder.of(box(17, 5, 15), cell -> false)) {
            assertThat(cell.dy() == 0 || done.contains(List.of(cell.dx(), cell.dy() - 1, cell.dz())))
                    .as("ground below %s", cell).isTrue();
            done.add(List.of(cell.dx(), cell.dy(), cell.dz()));
        }
    }

    @Test
    @DisplayName("goes around once per lap, from each place to the next one")
    void onceAround() {
        var cells = box(12, 3, 9);
        var box = HandBuildOrder.bounds(cells);
        var places = HandBuildOrder.of(cells, cell -> false).stream()
                .map(cell -> HandBuildOrder.place(cell, box)).toList();
        long changes = IntStream.range(1, places.size())
                .filter(i -> !places.get(i).equals(places.get(i - 1))).count();
        assertThat(changes + 1).as("no place is visited twice").isEqualTo(Set.copyOf(places).size())
                .isLessThanOrEqualTo(12);

        List<BuildPlan.Placement> walls = HandBuildOrder.of(cells, cell -> false).stream()
                .filter(cell -> cell.dy() == 0 && box.depth(cell.dx(), cell.dz()) == 1).toList();
        for (int i = 1; i < walls.size(); i++) {
            assertThat(Math.abs(walls.get(i).dx() - walls.get(i - 1).dx())
                    + Math.abs(walls.get(i).dz() - walls.get(i - 1).dz()))
                    .as("the next piece of wall is near").isLessThanOrEqualTo(2 * HandBuildOrder.PIECE);
        }
    }

    @Test
    @DisplayName("places torches after the walls of their lap")
    void lateOnesLast() {
        var torch = new BuildPlan.Placement(2, 0, 2, "minecraft:wall_torch");
        var cells = new ArrayList<>(box(3, 4, 3));
        cells.set(0, torch);
        assertThat(HandBuildOrder.of(cells, cell -> cell.palette().contains("torch")).indexOf(torch)).isEqualTo(26);
    }

    @Test
    @DisplayName("knows how deep inside a block is")
    void depth() {
        var box = HandBuildOrder.bounds(box(7, 1, 5));
        assertThat(box.depth(2, 2)).isEqualTo(1);
        assertThat(box.depth(5, 4)).isEqualTo(3);
        assertThat(box.depth(1, 4)).isZero();
        assertThatThrownBy(() -> HandBuildOrder.bounds(List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThat(HandBuildOrder.of(List.of(), cell -> false)).isEmpty();
    }
}
