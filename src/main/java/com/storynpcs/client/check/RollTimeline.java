package com.storynpcs.client.check;

import com.storynpcs.service.CheckRoll;

import java.util.List;

/** What the dice show at each moment, from the throw until they lie still. */
public final class RollTimeline {

    static final long ROLL_MS = 1_100;
    /** How long a player looks at the result before the conversation goes on. */
    static final long LOOK_MS = 900;
    /** How long the result stays when there is no conversation to show it in. */
    static final long STAY_MS = 3_500;

    private final CheckRoll roll;
    private final long rollMs;
    private final long lookMs;
    private long startedAt;

    /** @param animated false for players who don't want to wait for dice */
    public RollTimeline(CheckRoll roll, long now, boolean animated) {
        this.roll = roll;
        this.startedAt = now;
        this.rollMs = roll.faces().isEmpty() || !animated ? 0 : ROLL_MS;
        this.lookMs = animated ? LOOK_MS : 0;
    }

    public CheckRoll roll() { return roll; }

    public boolean hasLanded(long now) { return now - startedAt >= rollMs; }

    /** Whether the next line still has to wait. */
    public boolean isCovering(long now) { return now - startedAt < rollMs + lookMs; }

    /** Whether to still show it where there is no conversation. */
    public boolean isShown(long now) { return now - startedAt < rollMs + STAY_MS; }

    /** The first click lets the dice land, the next one goes on. */
    public void skip(long now) { startedAt = now - (hasLanded(now) ? rollMs + lookMs : rollMs); }

    /** Counts the sides that came up so far. They change ever more slowly. */
    public int turn(long now) {
        double done = rollMs == 0 ? 1 : Math.max(0, Math.min(1, (now - startedAt) / (double) rollMs));
        return (int) (14 * (1 - (1 - done) * (1 - done)));
    }

    /** What each die shows now. */
    public List<Integer> faces(long now) {
        if (hasLanded(now)) return roll.faces();
        int turn = turn(now);
        return java.util.stream.IntStream.range(0, roll.faces().size()).map(die -> {
            int side = 1 + Math.floorMod((turn * 7 + die * 5) * 31 + turn, roll.sides());
            return side == roll.faces().get(die) ? 1 + side % roll.sides() : side; // the result is not given away
        }).boxed().toList();
    }
}
