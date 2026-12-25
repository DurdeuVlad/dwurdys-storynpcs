package com.storynpcs.command;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.entity.player.Player;

/** Operator levels 0 to 4 as server.properties and ops.json name them, on Minecraft's permission sets. */
public final class OpLevel {

    private OpLevel() {}

    public static boolean has(CommandSourceStack source, int level) {
        return source.permissions().hasPermission(permission(level));
    }

    public static boolean has(Player player, int level) {
        return player.permissions().hasPermission(permission(level));
    }

    public static LevelBasedPermissionSet permissions(int level) {
        return LevelBasedPermissionSet.forLevel(PermissionLevel.byId(level));
    }

    private static Permission permission(int level) {
        return new Permission.HasCommandLevel(PermissionLevel.byId(level));
    }
}
