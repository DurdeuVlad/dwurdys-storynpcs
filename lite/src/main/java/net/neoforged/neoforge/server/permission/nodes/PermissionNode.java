package net.neoforged.neoforge.server.permission.nodes;

import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/** Without a permission plugin, Bukkit gives it to operators, so the rule for that is not kept. */
public record PermissionNode<T>(String getNodeName) {
    public interface Rule<T> { T resolve(ServerPlayer player, UUID id, Object... context); }

    public PermissionNode(String mod, String name, PermissionTypes type, Rule<T> withoutPlugin) { this(mod + "." + name); }
}
