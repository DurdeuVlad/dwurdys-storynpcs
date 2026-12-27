package com.storynpcs.lite;

import com.mojang.serialization.Lifecycle;
import com.storynpcs.StoryNpcs;
import io.papermc.paper.ServerBuildInfo;
import io.papermc.paper.plugin.bootstrap.BootstrapContext;
import io.papermc.paper.plugin.bootstrap.PluginBootstrap;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.dimension.LevelStem;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.WorldLoadEvent;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Objects;

/**
 * Brings the two worlds of the dungeons. A world with a height and a sky of its own needs a data
 * pack that is there before any world is loaded, so this runs long before the plugin does.
 */
@SuppressWarnings("UnstableApiUsage")
public final class DungeonWorlds implements PluginBootstrap {
    private static final String FOLDER = "/dungeon_worlds";

    @Override public void bootstrap(BootstrapContext context) {
        // On another version Minecraft may not read the pack, and then it would not start at all.
        if (!ServerBuildInfo.buildInfo().minecraftVersionId().equals(StoryNpcsLitePlugin.BUILT_FOR)) return;
        context.getLifecycleManager().registerEventHandler(LifecycleEvents.DATAPACK_DISCOVERY.newHandler(event -> {
            try {
                URI folder = Objects.requireNonNull(getClass().getResource(FOLDER)).toURI();
                event.registrar().discoverPack(folder, "dungeons");
            } catch (IOException | URISyntaxException e) {
                context.getLogger().error("There are no dungeons, because their worlds cannot be read from the plugin's file", e);
            }
        }));
    }

    /**
     * Minecraft writes all dimensions into the level.dat of every world and refuses to start when it
     * does not know the kind of one of them. So ours are left out there, or nobody could start the
     * server any more after taking this plugin away. They come from the data pack at every start.
     */
    static final class LeftOut implements Listener {
        @EventHandler(priority = EventPriority.LOWEST) public void on(WorldLoadEvent event) {
            var level = ((CraftWorld) event.getWorld()).getHandle();
            var server = level.getServer();
            level.serverLevelData.customDimensions = withoutOurs(server.registryAccess().lookupOrThrow(Registries.LEVEL_STEM));
            // It was written before any plugin ran.
            level.levelStorageAccess.saveDataTag(server.registryAccess(), level.serverLevelData);
        }

        private static Registry<LevelStem> withoutOurs(Registry<LevelStem> all) {
            var others = new MappedRegistry<LevelStem>(Registries.LEVEL_STEM, Lifecycle.stable());
            all.entrySet().stream().filter(entry -> !entry.getKey().identifier().getNamespace().equals(StoryNpcs.MOD_ID))
                    .forEach(entry -> others.register(entry.getKey(), entry.getValue(), RegistrationInfo.BUILT_IN));
            return others.freeze();
        }
    }
}
