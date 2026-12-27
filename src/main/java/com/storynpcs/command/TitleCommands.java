package com.storynpcs.command;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.panel.PlayerPanels.TitleRow;
import com.storynpcs.domain.title.Title;
import com.storynpcs.editor.world.EntryIds;
import com.storynpcs.network.WorldEditor;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.runtime.title.PlayerTitles;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/** {@code /storynpcs title}: everybody wears their own; making and giving them needs the permission. */
final class TitleCommands {

    private static final String KEY = "command.storynpcs.title.";
    private static final ObjectMapper JSON = new ObjectMapper();

    private enum FieldKind { TEXT, YES_NO, COLOR }

    /** What {@code set} can change; the editor also has the conditions. */
    private static final Map<String, FieldKind> FIELDS = new TreeMap<>(Map.of(
            "name", FieldKind.TEXT, "color", FieldKind.COLOR, "about", FieldKind.TEXT,
            "keep", FieldKind.YES_NO, "hidden", FieldKind.YES_NO, "enabled", FieldKind.YES_NO));

    private TitleCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> create() {
        return Commands.literal("title")
                .then(Commands.literal("list").executes(TitleCommands::list))
                .then(Commands.literal("wear").then(Commands.argument("title_id", ResourceLocationArgument.id())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(own(ctx), builder))
                        .executes(ctx -> wear(ctx, id(ctx)))))
                .then(Commands.literal("off").executes(ctx -> wear(ctx, null)))
                .then(Commands.literal("give").requires(Right.TITLES::has)
                        .then(Commands.argument("players", EntityArgument.players())
                                .then(title().executes(TitleCommands::give))))
                .then(Commands.literal("take").requires(Right.TITLES::has)
                        .then(Commands.argument("players", EntityArgument.players())
                                .then(title().executes(TitleCommands::take))))
                .then(Commands.literal("info").requires(Right.TITLES::has).then(title().executes(TitleCommands::info)))
                .then(Commands.literal("new").requires(Right.TITLES::has).executes(TitleCommands::openNew))
                .then(Commands.literal("create").requires(Right.TITLES::has)
                        .then(Commands.argument("name", StringArgumentType.greedyString()).executes(TitleCommands::make)))
                .then(Commands.literal("edit").requires(Right.TITLES::has).then(title().executes(TitleCommands::edit)))
                .then(Commands.literal("delete").requires(Right.TITLES::has).then(title().executes(TitleCommands::delete)))
                .then(Commands.literal("set").requires(Right.TITLES::has)
                        .then(title().then(Commands.argument("field", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(FIELDS.keySet(), builder))
                                .then(Commands.argument("value", StringArgumentType.greedyString())
                                        .executes(TitleCommands::set)))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> title() {
        return Commands.argument("title_id", ResourceLocationArgument.id())
                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                        mod(ctx).getRegistry().getAllTitles().stream().map(title -> title.getId().toString()), builder));
    }

    // ---- helpers ----

    private static StoryNpcs mod(CommandContext<CommandSourceStack> ctx) {
        return StoryNpcsAccess.require(ctx.getSource().getLevel());
    }

    private static NamespacedId id(CommandContext<CommandSourceStack> ctx) {
        return NamespacedId.of(ResourceLocationArgument.getId(ctx, "title_id").toString());
    }

    private static Stream<String> own(CommandContext<CommandSourceStack> ctx) {
        return ctx.getSource().getEntity() instanceof ServerPlayer player
                ? mod(ctx).getPlayerTitles().rowsFor(player).stream().filter(TitleRow::earned).map(TitleRow::titleId)
                : Stream.empty();
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendFailure(PlayerText.of(KEY + key, args));
        return 0;
    }

    private static int done(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + key, args), true);
        return 1;
    }

    private static void say(CommandContext<CommandSourceStack> ctx, Component line) {
        ctx.getSource().sendSuccess(() -> line, false);
    }

    private static Title find(CommandContext<CommandSourceStack> ctx) {
        Title found = mod(ctx).getRegistry().getTitle(id(ctx)).orElse(null);
        if (found == null) fail(ctx, "unknown", id(ctx).toString());
        return found;
    }

    private static MutableComponent link(Component text, String command) {
        return Component.empty().append(text).withStyle(style -> style.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command))));
    }

    // ---- players ----

    private static int list(CommandContext<CommandSourceStack> ctx) {
        if (!ServerSettings.TITLES_ENABLED.get()) return fail(ctx, "turned_off");
        if (!(ctx.getSource().getEntity() instanceof ServerPlayer player)) return listAll(ctx);
        List<TitleRow> rows = mod(ctx).getPlayerTitles().rowsFor(player);
        if (rows.isEmpty()) return fail(ctx, "none");
        for (TitleRow row : rows) {
            Component name = Component.literal(row.name()).withStyle(style -> style.withColor(row.earned() ? row.color() : 0x9A9A9A));
            Component state = row.worn() ? link(PlayerText.of(KEY + "take_off"), "/storynpcs title off")
                    : row.earned() ? link(PlayerText.of(KEY + "wear"), "/storynpcs title wear " + row.titleId())
                    : PlayerText.of(KEY + "not_earned").withStyle(ChatFormatting.GRAY);
            MutableComponent line = Component.empty().append(name).append(" ").append(state);
            if (!row.about().isBlank()) line.append(Component.literal(" " + row.about()).withStyle(ChatFormatting.GRAY));
            say(ctx, line);
        }
        return rows.size();
    }

    private static int listAll(CommandContext<CommandSourceStack> ctx) {
        List<Title> all = mod(ctx).getRegistry().getAllTitles();
        if (all.isEmpty()) return fail(ctx, "none");
        all.forEach(title -> say(ctx, PlayerText.of(KEY + (title.isEnabled() ? "row" : "row_off"),
                PlayerTitles.text(title), title.getId().toString())));
        return all.size();
    }

    private static int wear(CommandContext<CommandSourceStack> ctx, NamespacedId id) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        if (!ServerSettings.TITLES_ENABLED.get()) return fail(ctx, "turned_off");
        if (!mod(ctx).getApplicationService().wearTitle(player.getUUID(), id)) return fail(ctx, "not_yours", id.toString());
        say(ctx, id == null ? PlayerText.of(KEY + "wears_none") : PlayerText.of(KEY + "wears",
                mod(ctx).getRegistry().getTitle(id).map(PlayerTitles::text).orElseGet(() -> Component.literal(id.toString()))));
        return 1;
    }

    private static int give(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        Title title = find(ctx);
        if (title == null) return 0;
        int given = 0;
        for (ServerPlayer player : EntityArgument.getPlayers(ctx, "players")) {
            if (mod(ctx).getApplicationService().earnTitle(player.getUUID(), title.getId())) given++;
        }
        if (given == 0) return fail(ctx, "had_it", title.getName());
        done(ctx, "given", title.getName(), given);
        return given;
    }

    private static int take(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        int taken = 0;
        for (ServerPlayer player : EntityArgument.getPlayers(ctx, "players")) {
            if (mod(ctx).getApplicationService().loseTitle(player.getUUID(), id(ctx))) taken++;
        }
        if (taken == 0) return fail(ctx, "had_none", id(ctx).toString());
        done(ctx, "taken", id(ctx).toString(), taken);
        // One that is earned by conditions comes back at once while they hold.
        mod(ctx).getRegistry().getTitle(id(ctx)).filter(title -> !title.getConditions().isEmpty())
                .ifPresent(title -> say(ctx, PlayerText.of(KEY + "comes_back")));
        return taken;
    }

    // ---- making ----

    private static int openNew(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        WorldEditor.openTitle(ctx.getSource().getPlayerOrException(), mod(ctx), null);
        return 1;
    }

    private static int edit(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        if (find(ctx) == null) return 0;
        WorldEditor.openTitle(player, mod(ctx), id(ctx));
        return 1;
    }

    private static int make(CommandContext<CommandSourceStack> ctx) {
        String name = StringArgumentType.getString(ctx, "name").trim();
        if (name.isEmpty() || name.length() > Title.MAX_NAME) return fail(ctx, "bad_name", Title.MAX_NAME);
        Title title = new Title(EntryIds.forName(name, "title",
                taken -> mod(ctx).getRegistry().getTitle(taken).isPresent()), name);
        return save(ctx, title) ? done(ctx, "created", name, title.getId().toString()) : 0;
    }

    private static boolean save(CommandContext<CommandSourceStack> ctx, Title title) {
        var service = mod(ctx).getApplicationService();
        var result = service.saveTitle(
                StoryNpcsCommands.commandMutationRequest(ctx, service, "title", "replace", title.getId()), title);
        if (!result.applied()) fail(ctx, "not_saved", result.formatReport(5));
        return result.applied();
    }

    private static int delete(CommandContext<CommandSourceStack> ctx) {
        Title title = find(ctx);
        if (title == null) return 0;
        var service = mod(ctx).getApplicationService();
        var result = service.deleteTitle(
                StoryNpcsCommands.commandMutationRequest(ctx, service, "title", "delete", title.getId()));
        return result.applied() ? done(ctx, "deleted", title.getName()) : fail(ctx, "not_saved", result.formatReport(5));
    }

    private static int info(CommandContext<CommandSourceStack> ctx) {
        Title title = find(ctx);
        if (title == null) return 0;
        say(ctx, PlayerText.of(KEY + (title.isEnabled() ? "row" : "row_off"), PlayerTitles.text(title), title.getId().toString()));
        say(ctx, Component.literal(String.format("  color: #%06X", title.getColor())));
        if (!title.getAbout().isBlank()) say(ctx, Component.literal("  about: " + title.getAbout()));
        say(ctx, Component.literal("  keep: " + title.isKeep() + ", hidden: " + title.isHidden()));
        say(ctx, PlayerText.of(KEY + "conditions", title.getConditions().size()));
        long wearing = ctx.getSource().getServer().getPlayerList().getPlayers().stream()
                .filter(player -> mod(ctx).getPlayerTitles().wornBy(player).filter(worn -> worn.getId().equals(title.getId()))
                        .isPresent()).count();
        say(ctx, PlayerText.of(KEY + "worn_by", wearing));
        return 1;
    }

    private static int set(CommandContext<CommandSourceStack> ctx) {
        Title title = find(ctx);
        if (title == null) return 0;
        String field = StringArgumentType.getString(ctx, "field");
        FieldKind kind = FIELDS.get(field);
        if (kind == null) return fail(ctx, "no_such_field", field, String.join(", ", FIELDS.keySet()));
        String value = StringArgumentType.getString(ctx, "value").trim();
        boolean readable = switch (kind) {
            case TEXT -> true;
            case YES_NO -> value.equals("true") || value.equals("false");
            case COLOR -> value.matches("#?[0-9a-fA-F]{6}");
        };
        if (!readable) return fail(ctx, "bad_value." + kind.name().toLowerCase(Locale.ROOT), field);
        ObjectNode tree = JSON.valueToTree(title);
        switch (kind) {
            case TEXT -> tree.put(field, value);
            case YES_NO -> tree.put(field, Boolean.parseBoolean(value));
            case COLOR -> tree.put(field, Integer.parseInt(value.replace("#", ""), 16));
        }
        try {
            return save(ctx, JSON.treeToValue(tree, Title.class)) ? done(ctx, "changed", title.getName(), field, value) : 0;
        } catch (JsonProcessingException refused) {
            return fail(ctx, "not_saved", refused.getCause() != null ? refused.getCause().getMessage()
                    : refused.getOriginalMessage());
        }
    }
}
