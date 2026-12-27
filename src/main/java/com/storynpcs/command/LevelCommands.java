package com.storynpcs.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.level.LevelGrowth;
import com.storynpcs.domain.level.LevelRange;
import com.storynpcs.domain.level.LevelSource;
import com.storynpcs.domain.level.NpcLevel;
import com.storynpcs.domain.level.NpcRank;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Locale;
import java.util.TreeSet;
import java.util.function.Consumer;

/** {@code /storynpcs level}: the levels of players and NPCs. */
final class LevelCommands {

    private static final String KEY = "command.storynpcs.level.";
    /** Rows of the table when the NPC's own levels are few. */
    private static final int TABLE_STEPS = 5;

    private LevelCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> create(SuggestionProvider<CommandSourceStack> npcIds) {
        var min = Commands.argument("min", IntegerArgumentType.integer(1, LevelRange.HIGHEST))
                .executes(ctx -> npc(ctx, IntegerArgumentType.getInteger(ctx, "min"), null));
        var max = Commands.argument("max", IntegerArgumentType.integer(1, LevelRange.HIGHEST))
                .executes(ctx -> npc(ctx, IntegerArgumentType.getInteger(ctx, "max"), null));
        for (NpcRank rank : NpcRank.values()) {
            String name = rank.name().toLowerCase(Locale.ROOT);
            min.then(Commands.literal(name).executes(ctx -> npc(ctx, IntegerArgumentType.getInteger(ctx, "min"), rank)));
            max.then(Commands.literal(name).executes(ctx -> npc(ctx, IntegerArgumentType.getInteger(ctx, "max"), rank)));
        }
        return Commands.literal("level")
                .executes(ctx -> own(ctx, ctx.getSource().getPlayerOrException()))
                .then(Commands.literal("get").requires(Right.PLAYERS::has)
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> own(ctx, EntityArgument.getPlayer(ctx, "player")))))
                .then(Commands.literal("set").requires(Right.PLAYERS::has)
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("level", IntegerArgumentType.integer(1, LevelRange.HIGHEST))
                                        .executes(LevelCommands::set))))
                .then(Commands.literal("npc").requires(Right.NPCS::has)
                        .then(Commands.argument("npc_id", ResourceLocationArgument.id()).suggests(npcIds)
                                .then(Commands.literal("none").executes(LevelCommands::none))
                                .then(Commands.literal("region").executes(LevelCommands::byRegion))
                                .then(min.then(max))))
                .then(Commands.literal("table").requires(Right.NPCS::has)
                        .then(Commands.argument("npc_id", ResourceLocationArgument.id()).suggests(npcIds)
                                .executes(LevelCommands::table)));
    }

    private static StoryNpcs mod(CommandContext<CommandSourceStack> ctx) {
        return StoryNpcsAccess.require(ctx.getSource().getLevel());
    }

    // ---- players ----

    private static int own(CommandContext<CommandSourceStack> ctx, ServerPlayer player) {
        var levels = mod(ctx).getPlayerLevels();
        int level = levels.of(player);
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "player", player.getScoreboardName(), level,
                PlayerText.of(KEY + "from." + levels.source().name().toLowerCase(Locale.ROOT))), false);
        levels.missing(player).ifPresent(missing -> ctx.getSource().sendSuccess(
                () -> PlayerText.of(KEY + "missing", missing, level + 1), false));
        if (!levels.inUse()) ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "unused"), false);
        return level;
    }

    private static int set(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(ctx, "player");
        var levels = mod(ctx).getPlayerLevels();
        if (!levels.set(player, IntegerArgumentType.getInteger(ctx, "level"))) {
            ctx.getSource().sendFailure(PlayerText.of(KEY + "not_ours",
                    PlayerText.of(KEY + "from." + levels.source().name().toLowerCase(Locale.ROOT))));
            return 0;
        }
        int now = levels.of(player);
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "set", player.getScoreboardName(), now), true);
        return now;
    }

    // ---- NPCs ----

    private static int npc(CommandContext<CommandSourceStack> ctx, int highest, NpcRank rank) {
        int lowest = IntegerArgumentType.getInteger(ctx, "min");
        if (highest < lowest) {
            ctx.getSource().sendFailure(PlayerText.of(KEY + "reversed"));
            return 0;
        }
        return change(ctx, npc -> {
            NpcLevel level = npc.getLevel() == null ? new NpcLevel() : npc.getLevel();
            level.setFrom(LevelSource.RANGE);
            level.setMin(lowest);
            level.setMax(highest);
            if (rank != null) level.setRank(rank);
            npc.setLevel(level);
        }, npc -> {
            String shownRank = npc.getLevel().getRank().name().toLowerCase(Locale.ROOT);
            return lowest == highest ? PlayerText.of(KEY + "npc_one", npc.getId().toString(), lowest, shownRank)
                    : PlayerText.of(KEY + "npc", npc.getId().toString(), lowest, highest, shownRank);
        });
    }

    private static int byRegion(CommandContext<CommandSourceStack> ctx) {
        return change(ctx, npc -> {
            NpcLevel level = npc.getLevel() == null ? new NpcLevel() : npc.getLevel();
            level.setFrom(LevelSource.REGION);
            npc.setLevel(level);
        }, npc -> PlayerText.of(KEY + "npc_region", npc.getId().toString()));
    }

    private static int none(CommandContext<CommandSourceStack> ctx) {
        return change(ctx, npc -> npc.setLevel(null), npc -> PlayerText.of(KEY + "npc_none", npc.getId().toString()));
    }

    private static int change(CommandContext<CommandSourceStack> ctx, Consumer<NpcDefinition> change,
                              java.util.function.Function<NpcDefinition, Component> answer) {
        NpcDefinition npc = StoryNpcsCommands.requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        var result = StoryNpcsCommands.mutateNpc(ctx, mod(ctx).getApplicationService(), npc.getId(), change);
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed",
                    result.formatReport(5)));
            return 0;
        }
        StoryNpcsCommands.refreshLoadedEntities(ctx.getSource(), npc.getId());
        NpcDefinition now = mod(ctx).getRegistry().getNpc(npc.getId()).orElse(npc);
        ctx.getSource().sendSuccess(() -> answer.apply(now), true);
        return 1;
    }

    /** What the NPC has at its levels, to compare with the players who are meant to fight it. */
    private static int table(CommandContext<CommandSourceStack> ctx) {
        NpcDefinition npc = StoryNpcsCommands.requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        NpcLevel level = npc.getLevel() == null ? new NpcLevel() : npc.getLevel();
        int highest = ServerSettings.LEVELS_MAX_LEVEL.get().intValue();
        LevelRange range = npc.getLevel() == null || level.getFrom() != LevelSource.RANGE
                ? new LevelRange(1, highest) : level.getRange().upTo(highest);
        var steps = new TreeSet<Integer>();
        for (int i = 0; i <= TABLE_STEPS; i++) {
            steps.add(range.min() + Math.round((range.max() - range.min()) * i / (float) TABLE_STEPS));
        }
        LevelGrowth growth = ServerSettings.levelGrowth();
        var stats = npc.getStats();
        var inventory = npc.getInventory();
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "table", npc.getId().toString(),
                level.getRank().name().toLowerCase(Locale.ROOT)), false);
        for (int at : steps) {
            double health = growth.health().factor(at, level.getRank(), level.getStatsFor());
            double damage = growth.damage().factor(at, level.getRank(), level.getStatsFor());
            double xp = growth.experience().factor(at, level.getRank(), level.getStatsFor());
            ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "table_row", at,
                    number(stats.getMaxHealth() * health), number(stats.getAttackDamage() * damage),
                    experience(Math.round(stats.getXpReward() * xp) + Math.round(inventory.getMinExp() * xp),
                            Math.round(stats.getXpReward() * xp) + Math.round(inventory.getMaxExp() * xp))), false);
        }
        return steps.size();
    }

    private static String experience(long least, long most) {
        return least == most ? String.valueOf(least) : least + " to " + most;
    }

    private static String number(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.format(Locale.ROOT, "%.1f", value);
    }
}
