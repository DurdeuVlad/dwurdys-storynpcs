package com.storynpcs.compat;

import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Seats riders at the height Minecraft 1.21 uses: on top of the vehicle, with
 * whoever bends their legs as much lower.
 * 1.20.1 puts everyone at three quarters of the vehicle's height, so riders
 * would sink into an NPC and float over a chair.
 */
public final class SeatHeight {

    private static final double LEGS = 0.6;

    private SeatHeight() {}

    public static void place(Entity vehicle, Entity rider, Entity.MoveFunction move) {
        if (!vehicle.hasPassenger(rider)) {
            return;
        }
        move.accept(rider, vehicle.getX(), y(vehicle, rider), vehicle.getZ());
    }

    private static double y(Entity vehicle, Entity rider) {
        double down = rider instanceof StoryNpcEntity npc ? npc.seatDepth() : rider instanceof Player ? LEGS : 0.0;
        return vehicle.getY() + vehicle.getBbHeight() - down;
    }
}
