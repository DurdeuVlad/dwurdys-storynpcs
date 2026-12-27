package com.storynpcs.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.item.Coins;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.util.Collection;
import java.util.List;

/** {@code /storynpcs coins}: players look at, send and take out their own; the staff can change everybody's. */
final class CoinCommands {

    private static final String KEY = "command.storynpcs.coins.";

    private CoinCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> create() {
        return Commands.literal("coins").executes(CoinCommands::own)
                .then(Commands.literal("pay").then(Commands.argument("player", EntityArgument.player())
                        .then(amount(1).executes(CoinCommands::pay))))
                .then(Commands.literal("withdraw").then(amount(1).executes(CoinCommands::withdraw)))
                .then(Commands.literal("deposit").executes(CoinCommands::deposit))
                .then(Commands.literal("of").requires(Right.COINS::has)
                        .then(Commands.argument("player", GameProfileArgument.gameProfile()).executes(CoinCommands::of)))
                .then(Commands.literal("give").requires(Right.COINS::has)
                        .then(Commands.argument("players", GameProfileArgument.gameProfile())
                                .then(amount(1).executes(CoinCommands::give))))
                .then(Commands.literal("take").requires(Right.COINS::has)
                        .then(Commands.argument("players", EntityArgument.players())
                                .then(amount(1).executes(CoinCommands::take))))
                .then(Commands.literal("set").requires(Right.COINS::has)
                        .then(Commands.argument("players", EntityArgument.players())
                                .then(amount(0).executes(CoinCommands::set))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, Integer> amount(int least) {
        return Commands.argument("amount", IntegerArgumentType.integer(least, ItemKind.MOST_COINS));
    }

    private static int amount(CommandContext<CommandSourceStack> ctx) {
        return IntegerArgumentType.getInteger(ctx, "amount");
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendFailure(PlayerText.of(KEY + key, args));
        return 0;
    }

    private static void say(CommandContext<CommandSourceStack> ctx, boolean toStaff, String key, Object... args) {
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + key, args), toStaff);
    }

    // ---- everybody ----

    private static int own(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        int held = Coins.held(player);
        int carried = held - Coins.inWallet(player);
        if (!ServerSettings.COINS_WALLET.get()) say(ctx, false, "own_carried", Coins.amount(carried));
        else if (carried > 0) say(ctx, false, "own_both", Coins.amount(Coins.inWallet(player)), Coins.amount(carried));
        else say(ctx, false, "own", Coins.amount(held));
        return held;
    }

    private static int pay(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer from = ctx.getSource().getPlayerOrException();
        ServerPlayer to = EntityArgument.getPlayer(ctx, "player");
        int amount = amount(ctx);
        if (!ServerSettings.COINS_PAYING.get()) return fail(ctx, "paying_off");
        if (from == to) return fail(ctx, "pay_self");
        if (Coins.held(from) < amount) return fail(ctx, "too_few", Coins.amount(Coins.held(from)));
        Coins.take(from, amount);
        Coins.give(to, amount);
        say(ctx, false, "paid", Coins.amount(amount), to.getDisplayName());
        to.sendSystemMessage(PlayerText.of(KEY + "got", Coins.amount(amount), from.getDisplayName()));
        return amount;
    }

    private static int withdraw(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        int amount = amount(ctx);
        if (!ServerSettings.COINS_WALLET.get() || !ServerSettings.COINS_WITHDRAWING.get()) return fail(ctx, "withdrawing_off");
        if (Coins.inWallet(player) < amount) return fail(ctx, "too_few", Coins.amount(Coins.inWallet(player)));
        Coins.withdraw(player, amount);
        say(ctx, false, "withdrawn", Coins.amount(amount));
        return amount;
    }

    private static int deposit(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        if (!ServerSettings.COINS_WALLET.get()) return fail(ctx, "withdrawing_off");
        int put = 0;
        for (var stack : player.getInventory().items) put += Coins.absorb(player, stack);
        if (put == 0) return fail(ctx, "nothing_to_deposit");
        say(ctx, false, "deposited", Coins.amount(put), Coins.amount(Coins.inWallet(player)));
        return put;
    }

    // ---- staff ----

    private static int of(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        int last = 0;
        for (var profile : GameProfileArgument.getGameProfiles(ctx, "player")) {
            ServerPlayer online = ctx.getSource().getServer().getPlayerList().getPlayer(profile.getId());
            long coins = online != null ? Coins.held(online)
                    : StoryNpcsAccess.require(ctx.getSource().getLevel()).getProgressionRepository().glance(profile.getId(),
                            progress -> progress.getLastCoins() + progress.getWaitingCoins()).orElse(0L);
            say(ctx, false, online != null ? "of" : "of_away", profile.getName(), Coins.amount(coins));
            last = (int) Math.min(coins, Integer.MAX_VALUE);
        }
        return last;
    }

    /** Also for players who are away, such as those who bought something in the shop of a server. */
    private static int give(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        int amount = amount(ctx);
        var profiles = GameProfileArgument.getGameProfiles(ctx, "players");
        StoryNpcs mod = StoryNpcsAccess.require(ctx.getSource().getLevel());
        for (var profile : profiles) {
            try {
                mod.getWallets().pay(ctx.getSource().getServer(), profile.getId(), amount);
            } catch (IOException | RuntimeException notSaved) {
                StoryNpcs.LOGGER.error("Could not give {} coins to {}", amount, profile.getName(), notSaved);
                return fail(ctx, "not_saved", profile.getName());
            }
            say(ctx, true, "given", Coins.amount(amount), profile.getName());
        }
        return profiles.size();
    }

    /** Nobody loses less than what was asked for, so that a conversation can tell by the result whether a player paid. */
    private static int take(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        int amount = amount(ctx);
        Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "players");
        List<ServerPlayer> able = players.stream().filter(player -> Coins.held(player) >= amount).toList();
        for (ServerPlayer player : players) {
            if (!able.contains(player)) {
                fail(ctx, "has_too_few", player.getDisplayName(), Coins.amount(Coins.held(player)));
                continue;
            }
            Coins.take(player, amount);
            say(ctx, true, "taken", Coins.amount(amount), player.getDisplayName());
        }
        return able.size();
    }

    private static int set(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "players");
        for (ServerPlayer player : players) {
            Coins.setWallet(player, amount(ctx));
            say(ctx, true, "set", player.getDisplayName(), Coins.amount(amount(ctx)));
        }
        return players.size();
    }
}
