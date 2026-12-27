package com.storynpcs.ai;

import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;
import java.util.function.BooleanSupplier;

/** Keeps an NPC that sits or sleeps from doing what others do while nothing is going on. */
public class NpcRestGoal extends Goal {

    private final BooleanSupplier rests;

    public NpcRestGoal(Flag held, BooleanSupplier rests) {
        this.rests = rests;
        setFlags(EnumSet.of(held));
    }

    @Override
    public boolean canUse() { return rests.getAsBoolean(); }
}
