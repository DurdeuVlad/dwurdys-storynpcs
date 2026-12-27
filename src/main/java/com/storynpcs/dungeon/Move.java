package com.storynpcs.dungeon;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/** Brings a player somewhere, safe and standing still. */
public final class Move {

    private Move() {}

    public static void to(ServerPlayer player, ServerLevel level, Vec3 place, float yaw, float pitch) {
        player.stopRiding();
        player.stopUsingItem();
        player.setPortalCooldown();
        player.teleportTo(level, place.x, place.y, place.z, Set.of(), yaw, pitch, true);
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
        player.resetFallDistance();
    }
}
