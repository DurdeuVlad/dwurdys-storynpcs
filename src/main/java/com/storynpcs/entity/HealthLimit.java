package com.storynpcs.entity;

import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;

/**
 * The game cuts the health of everything to 1024, while NPC files allow a hundred times that. It
 * only ever raises the limit, so a mod that raised it further keeps its own.
 */
public final class HealthLimit {

    public static final double MOST = 1_000_000;

    /** What the game allows by itself. */
    static final float OF_THE_GAME = 1024;

    private HealthLimit() {}

    /** Once, while the game starts, on the server and on every client. */
    public static void raise() {
        if (Attributes.MAX_HEALTH.value() instanceof RangedAttribute health && health.maxValue < MOST) {
            health.maxValue = MOST;
        }
    }
}
