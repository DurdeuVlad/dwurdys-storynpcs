package com.storynpcs.compat;

import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Seats riders at the height Minecraft 1.21 uses: on top of the vehicle, with
 * players and human-shaped NPCs 0.6 blocks lower because they bend their legs.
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
        return vehicle.getY() + vehicle.getBbHeight() - (bendsLegs(rider) ? LEGS : 0.0);
    }

    private static boolean bendsLegs(Entity rider) {
        if (rider instanceof StoryNpcEntity npc) {
            var definition = npc.getDefinition();
            return definition.isEmpty() || definition.get().getDisplay().getVariant().isHumanoid();
        }
        return rider instanceof Player;
    }
}
