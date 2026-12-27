package com.storynpcs.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.board.BoardTask;
import com.storynpcs.domain.board.QuestBoard;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.editor.world.EntryIds;
import com.storynpcs.network.WorldEditor;
import com.storynpcs.permission.ContentCommands;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;

/** {@code /storynpcs board}: everybody can accept a shared task; the rest makes boards without the editor. */
final class BoardCommands {

    private static final String KEY = "command.storynpcs.board.";

    private BoardCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> create() {
        return Commands.literal("board")
                .then(Commands.literal("accept").executes(BoardCommands::accept))
                .then(literal("list").executes(BoardCommands::list))
                .then(literal("info").then(board().executes(BoardCommands::info)))
                .then(literal("open").then(board()
                        .executes(ctx -> open(ctx, List.of(ctx.getSource().getPlayerOrException())))
                        .then(Commands.argument("players", EntityArgument.players())
                                .executes(ctx -> open(ctx, EntityArgument.getPlayers(ctx, "players"))))))
                .then(literal("reset").then(Commands.argument("players", EntityArgument.players())
                        .then(board().executes(BoardCommands::reset))))
                .then(literal("create").then(Commands.argument("name", StringArgumentType.greedyString())
                        .executes(BoardCommands::createBoard)))
                .then(literal("new").executes(BoardCommands::openNew))
                .then(literal("edit").then(board().executes(BoardCommands::openEditor)))
                .then(literal("enable").then(board().executes(ctx -> enable(ctx, true))))
                .then(literal("disable").then(board().executes(ctx -> enable(ctx, false))))
                .then(literal("delete").then(board().executes(BoardCommands::delete)))
                .then(literal("set").then(board().then(path().then(value(false)
                        .executes(ctx -> edit(ctx, board -> BoardPath.set(board, path(ctx), value(ctx))))))))
                .then(literal("add").then(board().then(path().then(value(true)
                        .executes(ctx -> edit(ctx, board -> BoardPath.add(board, path(ctx), value(ctx))))))))
                .then(literal("remove").then(board().then(path()
                        .executes(ctx -> edit(ctx, board -> BoardPath.remove(board, path(ctx)))))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> literal(String word) {
        return Commands.literal(word).requires(Right.BOARDS::has);
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> board() {
        return Commands.argument("board_id", ResourceLocationArgument.id()).suggests((ctx, builder) ->
                SharedSuggestionProvider.suggest(mod(ctx).getRegistry().getAllBoards().stream()
                        .map(board -> board.getId().toString()), builder));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> path() {
        return Commands.argument("path", StringArgumentType.word()).suggests((ctx, builder) ->
                SharedSuggestionProvider.suggest(BoardPath.suggest(mod(ctx).getRegistry().getBoard(id(ctx)).orElse(null),
                        builder.getRemaining()), builder));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> value(boolean adding) {
        return Commands.argument("value", StringArgumentType.greedyString()).suggests((ctx, builder) ->
                SharedSuggestionProvider.suggest(BoardPath.suggestValues(path(ctx), adding), builder));
    }

    // ---- helpers ----

    private static StoryNpcs mod(CommandContext<CommandSourceStack> ctx) {
        return StoryNpcsAccess.require(ctx.getSource().getLevel());
    }

    private static NamespacedId id(CommandContext<CommandSourceStack> ctx) {
        return NamespacedId.of(ResourceLocationArgument.getId(ctx, "board_id").toString());
    }

    private static String path(CommandContext<CommandSourceStack> ctx) { return StringArgumentType.getString(ctx, "path"); }

    private static String value(CommandContext<CommandSourceStack> ctx) { return StringArgumentType.getString(ctx, "value"); }

    private static int fail(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendFailure(PlayerText.of(KEY + key, args));
        return 0;
    }

    private static int done(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + key, args), true);
        return 1;
    }

    private static void say(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + key, args), false);
    }

    private static QuestBoard find(CommandContext<CommandSourceStack> ctx) {
        QuestBoard found = mod(ctx).getRegistry().getBoard(id(ctx)).orElse(null);
        if (found == null) fail(ctx, "unknown", id(ctx).toString());
        return found;
    }

    private static Component link(NamespacedId id) {
        String command = "/storynpcs board info " + id;
        return Component.literal(id.toString()).withStyle(style -> style.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command))));
    }

    // ---- players ----

    private static int accept(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return mod(ctx).getQuestBoards().accept(ctx.getSource().getPlayerOrException()) ? 1 : 0;
    }

    private static int open(CommandContext<CommandSourceStack> ctx, Collection<ServerPlayer> players) {
        QuestBoard board = find(ctx);
        if (board == null) return 0;
        if (!ServerSettings.BOARDS_ENABLED.get()) return fail(ctx, "turned_off");
        int opened = (int) players.stream().filter(player -> mod(ctx).getQuestBoards().open(player, board.getId())).count();
        return opened == 0 ? fail(ctx, "nobody_can_use", board.getName()) : done(ctx, "opened", board.getName(), opened);
    }

    /** New tasks, swaps and a closed chest, as when the time is over. Nobody gets an old chest for it. */
    private static int reset(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        QuestBoard board = find(ctx);
        if (board == null) return 0;
        int changed = 0;
        for (ServerPlayer player : EntityArgument.getPlayers(ctx, "players")) {
            if (mod(ctx).getApplicationService().forgetBoard(player.getUUID(), board.getId())) changed++;
        }
        return changed == 0 ? fail(ctx, "nothing_to_reset", board.getName()) : done(ctx, "reset", board.getName(), changed);
    }

    // ---- looking ----

    private static int list(CommandContext<CommandSourceStack> ctx) {
        List<QuestBoard> all = mod(ctx).getRegistry().getAllBoards().stream()
                .sorted(Comparator.comparing(QuestBoard::getName, String.CASE_INSENSITIVE_ORDER)).toList();
        if (all.isEmpty()) return fail(ctx, "none");
        if (!ServerSettings.BOARDS_ENABLED.get()) say(ctx, "turned_off");
        all.forEach(board -> say(ctx, board.isEnabled() ? "row" : "row_off", board.getName(), link(board.getId()),
                board.getTasks().size()));
        return all.size();
    }

    private static int info(CommandContext<CommandSourceStack> ctx) {
        QuestBoard board = find(ctx);
        if (board == null) return 0;
        say(ctx, board.isEnabled() ? "row" : "row_off", board.getName(), link(board.getId()), board.getTasks().size());
        say(ctx, "gives." + board.getReset().name().toLowerCase(Locale.ROOT), board.getTasksPerPlayer(), board.getResetHours());
        for (int i = 0; i < board.getTasks().size(); i++) {
            BoardTask task = board.getTasks().get(i);
            say(ctx, "task", i + 1, task.getKey(), words(task), task.getRewards().size());
        }
        if (board.getChest().isEmpty()) say(ctx, "no_chest");
        else say(ctx, "chest", board.getTasksForChest() == 0 ? board.getTasksPerPlayer() : board.getTasksForChest(),
                board.getChest().size());
        return 1;
    }

    private static String words(BoardTask task) {
        if (task.getQuest() != null) return "quest " + task.getQuest();
        if (task.getStep() == null || task.getStep().getType() == null) return "?";
        String amount = task.leastCount() == task.highestCount() ? "" + task.leastCount()
                : task.leastCount() + "-" + task.highestCount();
        return task.getStep().getType().name().toLowerCase(Locale.ROOT) + " " + String.join(", ", task.targets()) + " " + amount;
    }

    // ---- the file ----

    /** One that works at once, to change from there. */
    private static int createBoard(CommandContext<CommandSourceStack> ctx) {
        String name = StringArgumentType.getString(ctx, "name").trim();
        if (name.isEmpty() || name.length() > QuestBoard.MAX_NAME) return fail(ctx, "bad_name", QuestBoard.MAX_NAME);
        QuestBoard board = new QuestBoard(EntryIds.forName(name, "board",
                taken -> mod(ctx).getRegistry().getBoard(taken).isPresent()), name);
        board.startWithExamples();
        return save(ctx, board) ? done(ctx, "created", name, link(board.getId()), "/storynpcs board open " + board.getId()) : 0;
    }

    private static int openNew(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        WorldEditor.openBoard(ctx.getSource().getPlayerOrException(), mod(ctx), null);
        return 1;
    }

    private static int openEditor(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        if (find(ctx) == null) return 0;
        WorldEditor.openBoard(player, mod(ctx), id(ctx));
        return 1;
    }

    private static int enable(CommandContext<CommandSourceStack> ctx, boolean on) {
        QuestBoard board = find(ctx);
        if (board == null) return 0;
        QuestBoard changed = board.copy();
        changed.setEnabled(on);
        return save(ctx, changed) ? done(ctx, on ? "enabled" : "disabled", board.getName()) : 0;
    }

    private static int edit(CommandContext<CommandSourceStack> ctx, UnaryOperator<QuestBoard> change) {
        QuestBoard board = find(ctx);
        if (board == null) return 0;
        QuestBoard changed;
        try {
            changed = change.apply(board);
        } catch (IllegalArgumentException wrong) {
            return fail(ctx, "not_saved", String.valueOf(wrong.getMessage()));
        }
        if (!board.getId().equals(changed.getId())) return fail(ctx, "keeps_id");
        return save(ctx, changed) ? done(ctx, "changed", board.getName(), path(ctx)) : 0;
    }

    private static boolean save(CommandContext<CommandSourceStack> ctx, QuestBoard board) {
        QuestBoard before = mod(ctx).getRegistry().getBoard(board.getId()).orElse(null);
        if (!Right.ADMIN.has(ctx.getSource()) && ContentCommands.addsAny(before, board)) {
            fail(ctx, "commands_need_admin", Right.ADMIN.nodeName());
            return false;
        }
        var service = mod(ctx).getApplicationService();
        var result = service.saveBoard(
                StoryNpcsCommands.commandMutationRequest(ctx, service, "board", "replace", board.getId()), board);
        if (!result.applied()) fail(ctx, "not_saved", result.formatReport(5));
        return result.applied();
    }

    private static int delete(CommandContext<CommandSourceStack> ctx) {
        QuestBoard board = find(ctx);
        if (board == null) return 0;
        var service = mod(ctx).getApplicationService();
        var result = service.deleteBoard(
                StoryNpcsCommands.commandMutationRequest(ctx, service, "board", "delete", board.getId()));
        return result.applied() ? done(ctx, "deleted", board.getName()) : fail(ctx, "not_saved", result.formatReport(5));
    }
}
