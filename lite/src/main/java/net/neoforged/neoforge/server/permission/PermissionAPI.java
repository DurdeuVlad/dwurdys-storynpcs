package net.neoforged.neoforge.server.permission;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;

/** Asks Bukkit, and so LuckPerms or whatever else manages permissions on the server. */
public final class PermissionAPI {
    private PermissionAPI() {}

    public static boolean getPermission(ServerPlayer player, PermissionNode<Boolean> node) {
        return player.getBukkitEntity().hasPermission(node.getNodeName());
    }
}
