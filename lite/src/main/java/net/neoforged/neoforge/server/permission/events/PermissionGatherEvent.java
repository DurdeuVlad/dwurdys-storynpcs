package net.neoforged.neoforge.server.permission.events;

import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import org.bukkit.Bukkit;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;

public abstract class PermissionGatherEvent extends Event {
    /** Tells Bukkit about them, so that permission plugins can suggest their names. */
    public static final class Nodes extends PermissionGatherEvent {
        public void addNodes(PermissionNode<?>... nodes) {
            var plugins = Bukkit.getPluginManager();
            for (var node : nodes) {
                if (plugins.getPermission(node.getNodeName()) == null) {
                    plugins.addPermission(new Permission(node.getNodeName(), PermissionDefault.OP));
                }
            }
        }
    }
}
