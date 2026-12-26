package com.storynpcs.lite;

import com.storynpcs.StoryNpcs;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.bukkit.plugin.java.JavaPlugin;

/** Shows what the mod would open in its own screens. */
final class Screens {
    private final JavaPlugin plugin;

    Screens(JavaPlugin plugin, StoryNpcs mod, PayloadRegistrar answers) { this.plugin = plugin; }

    static boolean shows(CustomPacketPayload.Type<?> type) { return true; }

    void show(ServerPlayer player, CustomPacketPayload payload) {
        plugin.getLogger().info("TODO " + payload);
    }
}
