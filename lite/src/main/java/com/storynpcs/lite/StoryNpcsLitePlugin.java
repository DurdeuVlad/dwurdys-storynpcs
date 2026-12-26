package com.storynpcs.lite;

import com.mojang.brigadier.CommandDispatcher;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.command.StoryNpcsCommands;
import com.storynpcs.lite.entity.Loading;
import com.storynpcs.lite.entity.NpcBody;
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
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.bukkit.plugin.java.JavaPlugin;

/** Runs the server side of StoryNPCs on Paper and shows its windows with what Minecraft itself has. */
public final class StoryNpcsLitePlugin extends JavaPlugin {
    private static final String BUILT_FOR = "1.21.11";

    private StoryNpcs mod;
    private Screens screens;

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
        ModList.get().add(StoryNpcs.MOD_ID, getPluginMeta().getVersion());
        FMLPaths.setConfig(getDataFolder().toPath());
        Texts.register(this);

        IEventBus setup = new IEventBus();
        mod = new StoryNpcs(setup, new ModContainer(getPluginMeta().getVersion()));
        StoryNpcsAccess.set(mod);
        var messages = setup.post(new RegisterPayloadHandlersEvent());
        screens = new Screens(this, messages.registrar(StoryNpcs.MOD_ID));
        PacketDistributor.setScreen(screens::show);

        getServer().getPluginManager().registerEvents(new Bridge(screens), this);
        getServer().getPluginManager().registerEvents(new Tools(), this);
        getServer().getPluginManager().registerEvents(new Loading(this), this);
        Paper.describeToClients(StoryNpcsCommands.TargetArgument.class, IdentifierArgument.id());
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            NeoForge.EVENT_BUS.post(new RegisterCommandsEvent(commands(),
                    CommandBuildContext.simple(server.registryAccess(), FeatureFlags.DEFAULT_FLAGS)));
            LiteCommands.register(commands(), screens);
        });
        NeoForge.EVENT_BUS.post(new ServerAboutToStartEvent(server));
    }

    /** Paper's own type of a command source is the one of Minecraft, under a narrower name. */
    @SuppressWarnings("unchecked")
    private static CommandDispatcher<CommandSourceStack> commands() {
        return (CommandDispatcher<CommandSourceStack>) (CommandDispatcher<?>) PaperCommands.INSTANCE.getDispatcherInternal();
    }

    @Override public void onDisable() {
        if (mod == null) return;
        MinecraftServer server = MinecraftServer.getServer();
        for (var level : server.getAllLevels()) {
            for (var entity : level.getAllEntities()) {
                if (entity instanceof NpcBody npc) npc.keepForLastSave();
            }
        }
        NeoForge.EVENT_BUS.post(new ServerStoppingEvent(server));
        NeoForge.EVENT_BUS.post(new ServerStoppedEvent(server));
        NeoForge.EVENT_BUS.clear();
    }
}
