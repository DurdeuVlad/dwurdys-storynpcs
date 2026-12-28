package com.storynpcs.lite;

import com.mojang.brigadier.CommandDispatcher;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.command.StoryNpcsCommands;
import com.storynpcs.lite.board.BoardKeeper;
import com.storynpcs.lite.entity.Loading;
import com.storynpcs.lite.entity.NpcBody;
import com.storynpcs.lite.site.Arrows;
import com.storynpcs.lite.site.Ground;
import com.storynpcs.lite.skin.Skins;
import com.storynpcs.lite.window.Screens;
import io.papermc.paper.command.brigadier.PaperCommands;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.flag.FeatureFlags;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;

/** Runs the server side of StoryNPCs on Paper and shows its windows with what Minecraft itself has. */
public final class StoryNpcsLitePlugin extends JavaPlugin {
    static final String BUILT_FOR = "1.21.11";
    private static final int LOOK_AT_SETTINGS_TICKS = 40;

    private StoryNpcs mod;
    private Screens screens;
    private Skins skins;
    private BoardKeeper boards;

    @Override public void onEnable() {
        String running = SharedConstants.getCurrentVersion().name();
        if (!running.equals(BUILT_FOR)) {
            getLogger().severe("This file is for Minecraft " + BUILT_FOR + ", but the server runs " + running
                    + ". Get the StoryNPCs Lite file for " + running + ". Nothing was changed.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        MinecraftServer server = MinecraftServer.getServer();
        if (server.overworld() != null) {
            getLogger().severe("StoryNPCs Lite can only start together with the server. Restart the server.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        ModData.open(getFile().toPath());
        var container = new ModContainer(StoryNpcs.MOD_ID, "StoryNPCs Lite", getPluginMeta().getVersion());
        ModList.get().add(container);
        FMLPaths.setConfig(getDataFolder().toPath());
        Texts.register(this);

        IEventBus setup = new IEventBus();
        mod = new StoryNpcs(setup, container);
        openSettings(setup, container.settings());
        StoryNpcsAccess.set(mod);
        setup.post(new FMLCommonSetupEvent());
        var messages = setup.post(new RegisterPayloadHandlersEvent());
        screens = new Screens(this, messages.registrar(StoryNpcs.MOD_ID));
        PacketDistributor.setScreen(screens::show);

        getServer().getPluginManager().registerEvents(new Bridge(screens), this);
        getServer().getPluginManager().registerEvents(new DungeonWorlds.LeftOut(), this);
        getServer().getPluginManager().registerEvents(new Tools(), this);
        getServer().getPluginManager().registerEvents(new Money.Clicks(), this);
        getServer().getPluginManager().registerEvents(new Loading(this), this);
        getServer().getPluginManager().registerEvents(new NameTitles(), this);
        getServer().getPluginManager().registerEvents(new Ground(), this);
        getServer().getPluginManager().registerEvents(new Arrows(), this);
        boards = new BoardKeeper(mod);
        getServer().getPluginManager().registerEvents(boards, this);
        skins = new Skins(this, getFile().toPath());
        try {
            skins.open();
        } catch (IOException e) {
            getLogger().warning("NPCs go without their skins: " + e);
        }
        NeoForge.EVENT_BUS.post(new PermissionGatherEvent.Nodes());
        Paper.describeToClients(StoryNpcsCommands.TargetArgument.class, IdentifierArgument.id());
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            NeoForge.EVENT_BUS.post(new RegisterCommandsEvent(commands(),
                    CommandBuildContext.simple(server.registryAccess(), FeatureFlags.DEFAULT_FLAGS)));
            LiteCommands.register(commands(), screens, skins);
        });
        NeoForge.EVENT_BUS.post(new ServerAboutToStartEvent(server));
    }

    private void openSettings(IEventBus setup, ModConfigSpec settings) {
        var file = getDataFolder().toPath().resolve("config.yml");
        try {
            settings.open(file, getLogger()::warning);
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().severe("config.yml cannot be read, so every setting has its default until you repair it and restart: "
                    + e.getMessage());
            return;
        }
        getServer().getScheduler().runTaskTimer(this, () -> {
            try {
                if (!settings.readAgainIfChanged(getLogger()::warning)) return;
                setup.post(new ModConfigEvent.Reloading(new ModConfig(settings)));
                getLogger().info("config.yml was changed and counts now.");
            } catch (IOException | InvalidConfigurationException e) {
                getLogger().warning("config.yml was changed but cannot be read, so the settings stay as they were: "
                        + e.getMessage());
            }
        }, LOOK_AT_SETTINGS_TICKS, LOOK_AT_SETTINGS_TICKS);
    }

    /** Paper's own type of a command source is the one of Minecraft, under a narrower name. */
    @SuppressWarnings("unchecked")
    private static CommandDispatcher<CommandSourceStack> commands() {
        return (CommandDispatcher<CommandSourceStack>) (CommandDispatcher<?>) PaperCommands.INSTANCE.getDispatcherInternal();
    }

    @Override public void onDisable() {
        if (mod == null) return;
        MinecraftServer server = MinecraftServer.getServer();
        boards.clear();
        for (var level : server.getAllLevels()) {
            for (var entity : level.getAllEntities()) {
                if (entity instanceof NpcBody npc) npc.keepForLastSave();
            }
        }
        NeoForge.EVENT_BUS.post(new ServerStoppingEvent(server));
        NeoForge.EVENT_BUS.post(new ServerStoppedEvent(server));
        NeoForge.EVENT_BUS.clear();
        for (var level : server.getAllLevels()) level.getDataStorage().saveAndJoin();
        ModData.close();
        skins.close();
        loadAllClasses();
    }

    /**
     * Paper closes the plugin's jar now and saves the worlds afterwards. A class that is needed for
     * the first time in that save could not be read any more, and the server would stop half saved.
     */
    private void loadAllClasses() {
        try (var jar = new java.util.jar.JarFile(getFile())) {
            for (var entry : java.util.Collections.list(jar.entries())) {
                String name = entry.getName();
                if (!name.endsWith(".class") || name.startsWith("META-INF/") || name.endsWith("-info.class")) continue;
                try {
                    Class.forName(name.substring(0, name.length() - ".class".length()).replace('/', '.'),
                            false, getClassLoader());
                } catch (ClassNotFoundException | LinkageError unusable) {
                    // Part of a library, for something this server does not have.
                }
            }
        } catch (java.io.IOException e) {
            getSLF4JLogger().warn("Could not read the plugin's own file while stopping", e);
        }
    }
}
