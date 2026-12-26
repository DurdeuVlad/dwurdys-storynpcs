package com.storynpcs.lite;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.storynpcs.command.OpLevel;
import com.storynpcs.lite.skin.Skins;
import com.storynpcs.lite.window.Screens;
import com.storynpcs.permission.Right;
import com.storynpcs.lite.window.Window;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** What a plugin needs beside the commands of the mod: there is no creative tab to take the tools from. */
final class LiteCommands {
    private static final String TEXT = "command.storynpcs.lite.";

    private LiteCommands() {}

    static void register(CommandDispatcher<CommandSourceStack> commands, Screens screens, Skins skins) {
        commands.register(Commands.literal("storynpcs").then(tools()).then(Commands.literal("skins")
                .requires(Right.NPCS::has).executes(call -> {
                    int players = skins.offerAll();
                    call.getSource().sendSuccess(() -> Component.translatable(TEXT + "skins", players), false);
                    return players;
                })).then(Commands.literal("tracker")
                .requires(CommandSourceStack::isPlayer).executes(call -> {
                    boolean shown = screens.toggleTracker(call.getSource().getPlayerOrException());
                    call.getSource().sendSuccess(() -> Component.translatable(TEXT + (shown ? "tracker_on" : "tracker_off")), false);
                    return 1;
                })));
        commands.register(Commands.literal("journal").requires(CommandSourceStack::isPlayer).executes(call -> {
            call.getSource().getPlayerOrException().getBukkitEntity().performCommand("storynpcs panel quests");
            return 1;
        }));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> tools() {
        return Commands.literal("tool").requires(source -> OpLevel.has(source, 2))
                .executes(call -> {
                    choose(call.getSource().getPlayerOrException());
                    return 1;
                })
                .then(Commands.argument("name", StringArgumentType.word())
                        .suggests((call, typed) -> SharedSuggestionProvider.suggest(byName().keySet(), typed))
                        .executes(call -> give(call.getSource(), StringArgumentType.getString(call, "name"),
                                List.of(call.getSource().getPlayerOrException())))
                        .then(Commands.argument("players", EntityArgument.players())
                                .executes(call -> give(call.getSource(), StringArgumentType.getString(call, "name"),
                                        EntityArgument.getPlayers(call, "players")))));
    }

    /** "wand" for npc_wand. */
    private static Map<String, Tool> byName() {
        Map<String, Tool> tools = new TreeMap<>();
        Tool.all().forEach((id, tool) -> tools.put(id.replaceFirst("^npc_", ""), tool));
        return tools;
    }

    private static void choose(ServerPlayer player) {
        Window window = new Window(player, Component.translatable("gui.storynpcs.lite.tools"));
        for (Tool tool : byName().values()) {
            window.button(tool.toStack().getHoverName(), () -> hand(player, tool));
        }
        window.open();
    }

    private static int give(CommandSourceStack source, String name, Collection<ServerPlayer> players) {
        Tool tool = byName().get(name);
        if (tool == null) {
            source.sendFailure(Component.translatable(TEXT + "no_tool", name, String.join(", ", byName().keySet())));
            return 0;
        }
        for (ServerPlayer player : players) hand(player, tool);
        source.sendSuccess(() -> Component.translatable(TEXT + "tool_given", tool.toStack().getHoverName(), players.size()), true);
        return players.size();
    }

    private static void hand(ServerPlayer player, Tool tool) {
        var stack = tool.toStack();
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }
}
