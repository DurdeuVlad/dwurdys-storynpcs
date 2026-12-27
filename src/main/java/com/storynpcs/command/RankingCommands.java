package com.storynpcs.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.ranking.RankingBy;
import com.storynpcs.domain.ranking.RankingPeriod;
import com.storynpcs.domain.ranking.RankingSheet;
import com.storynpcs.domain.ranking.ScoreFormat;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.runtime.ranking.RankingText;
import com.storynpcs.runtime.ranking.Rankings.Question;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** {@code /storynpcs ranking}: reads a ranking without a board, and leaves players out of all of them. */
final class RankingCommands {

    private static final String KEY = "command.storynpcs.ranking.";
    private static final int SHOWN = 10;

    private RankingCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> create() {
        var show = Commands.literal("show");
        for (RankingBy by : RankingBy.values()) {
            var what = Commands.literal(word(by));
            if (!by.needsTarget()) what.executes(ctx -> show(ctx, by, "", RankingPeriod.ALL_TIME));
            for (RankingPeriod period : RankingPeriod.values()) {
                if (by.target() == RankingBy.Target.NONE) {
                    what.then(Commands.literal(word(period)).executes(ctx -> show(ctx, by, "", period)));
                }
            }
            if (by.target() != RankingBy.Target.NONE) {
                // In quotes when it has a colon, as every command wants it.
                var target = Commands.argument("target", StringArgumentType.string())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                targets(ctx, by).map(StringArgumentType::escapeIfRequired), builder))
                        .executes(ctx -> show(ctx, by, StringArgumentType.getString(ctx, "target"), RankingPeriod.ALL_TIME));
                for (RankingPeriod period : RankingPeriod.values()) {
                    target.then(Commands.literal(word(period))
                            .executes(ctx -> show(ctx, by, StringArgumentType.getString(ctx, "target"), period)));
                }
                what.then(target);
            }
            show.then(what);
        }
        return Commands.literal("ranking").requires(Right.PLAYERS::has)
                .then(show)
                .then(Commands.literal("refresh").executes(RankingCommands::refresh))
                .then(Commands.literal("hide").then(Commands.argument("players", GameProfileArgument.gameProfile())
                        .executes(ctx -> hide(ctx, true))))
                .then(Commands.literal("unhide").then(Commands.argument("players", GameProfileArgument.gameProfile())
                        .executes(ctx -> hide(ctx, false))));
    }

    private static String word(Enum<?> value) { return value.name().toLowerCase(Locale.ROOT); }

    private static StoryNpcs mod(CommandContext<CommandSourceStack> ctx) {
        return StoryNpcsAccess.require(ctx.getSource().getLevel());
    }

    private static Stream<String> targets(CommandContext<CommandSourceStack> ctx, RankingBy by) {
        var registry = mod(ctx).getRegistry();
        return switch (by.target()) {
            case NPC -> registry.getAllNpcs().stream().map(npc -> npc.getId().toString());
            case FACTION -> registry.getAllFactions().stream().map(faction -> faction.getId().toString());
            case OBJECTIVE -> ctx.getSource().getServer().getScoreboard().getObjectiveNames().stream();
            case NONE -> Stream.empty();
        };
    }

    private static int show(CommandContext<CommandSourceStack> ctx, RankingBy by, String target, RankingPeriod period) {
        var rankings = mod(ctx).getRankings();
        RankingSheet sheet = rankings.sheet(ctx.getSource().getServer(), new Question(by, target, period, false),
                ScoreFormat.NUMBER, SHOWN);
        if (sheet.state() == RankingSheet.State.NOT_SET_UP) {
            ctx.getSource().sendFailure(PlayerText.of(KEY + "unknown", target));
            return 0;
        }
        MutableComponent title = RankingText.title("", by, sheet.target());
        Component since = RankingText.period(period);
        if (since != null) title.append(" (").append(since).append(")");
        ctx.getSource().sendSuccess(() -> title, false);
        List<RankingSheet.Line> lines = sheet.lines();
        if (lines.isEmpty()) ctx.getSource().sendSuccess(() -> RankingText.instead(sheet.state()), false);
        for (RankingSheet.Line line : lines) {
            ctx.getSource().sendSuccess(() -> Component.literal(line.place() + ". " + line.name() + "  ")
                    .withStyle(style -> style.withColor(RankingText.color(line.place())))
                    .append(Component.literal(line.value()).withStyle(style -> style.withColor(0xFFFFFF))), false);
        }
        return lines.size();
    }

    private static int refresh(CommandContext<CommandSourceStack> ctx) {
        mod(ctx).getRankings().refresh(ctx.getSource().getServer());
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "refreshed"), true);
        return 1;
    }

    private static int hide(CommandContext<CommandSourceStack> ctx, boolean hidden) throws CommandSyntaxException {
        var players = GameProfileArgument.getGameProfiles(ctx, "players");
        for (var player : players) {
            mod(ctx).getApplicationService().hideFromRankings(player.getId(), player.getName(), hidden);
            ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + (hidden ? "hidden" : "shown"), player.getName()), true);
        }
        mod(ctx).getRankings().refresh(ctx.getSource().getServer());
        return players.size();
    }
}
