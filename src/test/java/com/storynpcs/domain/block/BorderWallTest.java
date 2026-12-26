package com.storynpcs.domain.block;

import com.storynpcs.domain.block.BorderWall.Spot;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BorderWallTest {

    private static final double HALF = 0.3;
    private static final double TALL = 1.8;

    /** Five blocks from west to east (x 8 to 13), closing z 0 to 1. */
    private final BorderWall wall = BorderWall.of(10, 64, 0, true, 5, 10);

    private Spot hold(Spot from, Spot to) { return wall.hold(from, to, HALF, TALL); }

    @Test
    void theBlockIsInTheMiddle() {
        assertThat(wall.minX()).isEqualTo(8);
        assertThat(wall.maxX()).isEqualTo(13);
        BorderWall across = BorderWall.of(10, 64, 0, false, 1, 3);
        assertThat(across.minZ()).isZero();
        assertThat(across.maxZ()).isEqualTo(1);
        assertThat(across.maxY()).isEqualTo(67);
    }

    @Test
    void whoeverRunsAgainstItStaysInFrontAndKeepsSliding() {
        Spot held = hold(new Spot(10, 64, 1.5), new Spot(10.2, 64.4, 1.1));
        assertThat(held.z()).isBetween(1.3, 1.32);
        assertThat(held.x()).isEqualTo(10.2);
        assertThat(held.y()).isEqualTo(64.4);
        assertThat(hold(held, held)).isNull();
    }

    @Test
    void nobodyIsTooFastForIt() {
        Spot held = hold(new Spot(10, 64, -5), new Spot(10, 64, 8));
        assertThat(held.z()).isBetween(-0.32, -0.3);
    }

    @Test
    void theWayRoundAndOverItIsFree() {
        assertThat(hold(new Spot(14, 64, -2), new Spot(14, 64, 3))).isNull();
        assertThat(hold(new Spot(10, 74, -2), new Spot(10, 74, 3))).isNull();
        assertThat(hold(new Spot(10, 64, 3), new Spot(10, 64, 1.4))).isNull();
        assertThat(hold(new Spot(10, 64, 3), new Spot(10, 64, 9))).isNull();
    }

    @Test
    void itsEndsAreClosedToo() {
        Spot held = hold(new Spot(13.5, 64, 0.5), new Spot(13.1, 64, 0.5));
        assertThat(held.x()).isBetween(13.3, 13.32);
        assertThat(held.z()).isEqualTo(0.5);
    }

    @Test
    void nobodyStandsOnTopOfIt() {
        Spot held = hold(new Spot(10, 74.1, 0.8), new Spot(10, 73.8, 0.8));
        assertThat(held.z()).isGreaterThan(1.3);
        assertThat(held.y()).isEqualTo(73.8);
    }

    @Test
    void whoStoodInItWhenItClosedIsLetOutOnTheNearerSide() {
        assertThat(hold(new Spot(10, 64, 0.2), new Spot(10, 64, 0.2)).z()).isLessThan(-0.3);
        assertThat(hold(new Spot(10, 64, 0.9), new Spot(10, 64, 0.8)).z()).isGreaterThan(1.3);
    }
}
