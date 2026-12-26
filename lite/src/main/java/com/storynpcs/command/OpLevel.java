package com.storynpcs.command;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.entity.player.Player;

/**
 * Replaces the mod's class of this name: besides operators, whoever a permission plugin gives
 * {@code storynpcs.admin} counts as an operator of level 2 for everything in StoryNPCs.
 */
public final class OpLevel {
    public static final String ADMIN = "storynpcs.admin";
    private static final int ADMIN_LEVEL = 2;

    private OpLevel() {}

    public static boolean has(CommandSourceStack source, int level) {
        return source.permissions().hasPermission(permission(level))
                || level <= ADMIN_LEVEL && source.getEntity() instanceof Player player && isAdmin(player);
    }

    public static boolean has(Player player, int level) {
        return player.permissions().hasPermission(permission(level)) || level <= ADMIN_LEVEL && isAdmin(player);
    }

    private static boolean isAdmin(Player player) { return player.getBukkitEntity().hasPermission(ADMIN); }

    public static LevelBasedPermissionSet permissions(int level) {
        return LevelBasedPermissionSet.forLevel(PermissionLevel.byId(level));
    }

    private static Permission permission(int level) {
        return new Permission.HasCommandLevel(PermissionLevel.byId(level));
    }
}
