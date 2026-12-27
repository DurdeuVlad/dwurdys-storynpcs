package com.storynpcs.zone;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelHeightAccessor;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocks, people and the ground around them have to be turned in the same way. */
class ZoneFrameTest {

    @Test
    void peopleStandInTheMiddleOfTheirBlockHoweverItIsTurned() {
        for (int turns = 0; turns < 4; turns++) {
            ZoneFrame frame = new ZoneFrame(new BlockPos(-30, 60, 17), turns, 5, 4, 9);
            for (int x = 0; x < 5; x++) {
                for (int z = 0; z < 9; z++) {
                    BlockPos block = frame.block(x, 2, z);
                    assertThat(BlockPos.containing(frame.point(x + 0.5, 2, z + 0.5))).isEqualTo(block);
                    assertThat(frame.contains(block.getX(), block.getZ())).isTrue();
                }
            }
            assertThat(frame.contains(frame.end().getX(), frame.end().getZ())).isTrue();
            assertThat(frame.contains(frame.end().getX() + 1, frame.end().getZ())).isFalse();
        }
    }

    @Test
    void arrivalIsWhereSomebodyAskedForIt() {
        for (int turns = 0; turns < 4; turns++) {
            ZoneFrame frame = ZoneFrame.arrivingAt(new BlockPos(10, 70, -4), turns,
                    new ZoneManifest.Spot(3.5, 1, 8.5, 0), 5, 4, 9);
            assertThat(frame.block(3, 1, 8)).isEqualTo(new BlockPos(10, 70, -4));
            assertThat(frame.withFloor(5).block(3, 0, 8)).isEqualTo(new BlockPos(10, 5, -4));
        }
    }

    @Test
    void quarterTurnTurnsTheEyesAsWell() {
        ZoneFrame frame = new ZoneFrame(BlockPos.ZERO, 1, 5, 4, 9);
        // Somebody who looked north looks east.
        assertThat(frame.yaw(180)).isEqualTo(-90);
        assertThat(new ZoneFrame(BlockPos.ZERO, -1, 5, 4, 9).turns()).isEqualTo(3);
    }

    @Test
    void distanceAndOverlap() {
        ZoneFrame frame = new ZoneFrame(BlockPos.ZERO, 0, 5, 4, 9);
        assertThat(frame.distanceOutside(4, 8)).isZero();
        assertThat(frame.distanceOutside(5, 8)).isEqualTo(1);
        assertThat(frame.distanceOutside(-3, -4)).isEqualTo(5);
        assertThat(frame.overlaps(new ZoneFrame(new BlockPos(4, 0, 8), 0, 5, 4, 9))).isTrue();
        assertThat(frame.overlaps(new ZoneFrame(new BlockPos(5, 0, 0), 0, 5, 4, 9))).isFalse();
        assertThat(frame.overlaps(new ZoneFrame(new BlockPos(0, 4, 0), 0, 5, 4, 9))).isFalse();
    }

    @Test
    void aDeepZoneInAFlatWorldStandsOnTheBedrock() {
        ZoneFrame frame = new ZoneFrame(new BlockPos(0, 100, 0), 0, 5, 40, 9);
        LevelHeightAccessor world = LevelHeightAccessor.create(-64, 384);
        assertThat(frame.onGround(world, 70, 6).block(0, 6, 0).getY()).as("level with the land").isEqualTo(70);
        assertThat(frame.onGround(world, -60, 6).block(0, 0, 0).getY()).as("four blocks of land").isEqualTo(-63);
    }
}
