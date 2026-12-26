package com.storynpcs.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.history.FileHistory;
import com.storynpcs.network.WorldHistory;
import com.storynpcs.permission.Right;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * {@code /storynpcs history}: what was changed, and earlier versions to go back to. The console can
 * use it as well, for a server that nobody can join any more.
 */
final class HistoryCommands {

    private static final int MAX_LINES = 15;
    private static final String TEXT = "command.storynpcs.history.";

    /** Any part of the name will do: nobody remembers in which folder a file lies. */
    private static final SuggestionProvider<CommandSourceStack> FILES = (ctx, builder) -> {
        history(ctx).changed().stream().map(FileHistory.Entry::file)
                .filter(file -> file.toLowerCase(Locale.ROOT).contains(builder.getRemainingLowerCase()))
                .forEach(builder::suggest);
        return builder.buildFuture();
    };

    private HistoryCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("history").requires(Right.ADMIN::has)
                .executes(ctx -> list(ctx, ""))
                .then(Commands.literal("restore")
                        .then(Commands.argument("version", IntegerArgumentType.integer(1))
                                .then(Commands.argument("file", StringArgumentType.greedyString()).suggests(FILES)
                                        .executes(HistoryCommands::restore))))
                .then(Commands.argument("file", StringArgumentType.greedyString()).suggests(FILES)
                        .executes(HistoryCommands::show));
    }

    private static WorldHistory history(CommandContext<CommandSourceStack> ctx) {
        StoryNpcs mod = StoryNpcsAccess.require(ctx.getSource().getLevel());
        return new WorldHistory(ctx.getSource().getServer(), mod);
    }

    private static MutableComponent text(String key, Object... args) {
        return Component.translatableEscape(TEXT + key, args);
    }

    private static void say(CommandContext<CommandSourceStack> ctx, Component message) {
        ctx.getSource().sendSuccess(() -> message, false);
    }

    private static int list(CommandContext<CommandSourceStack> ctx, String part) {
        WorldHistory history = history(ctx);
        String wanted = part.toLowerCase(Locale.ROOT);
        List<FileHistory.Entry> found = history.changed().stream()
                .filter(entry -> entry.file().toLowerCase(Locale.ROOT).contains(wanted)
                        || history.name(entry.file()).getString().toLowerCase(Locale.ROOT).contains(wanted)).toList();
        if (found.isEmpty()) {
            if (part.isEmpty()) say(ctx, Component.translatable("gui.storynpcs.world.history.changed_nothing"));
            else ctx.getSource().sendFailure(text("nothing", part));
            return 0;
        }
        say(ctx, text("list"));
        Instant now = Instant.now();
        for (FileHistory.Entry entry : found.subList(0, Math.min(MAX_LINES, found.size()))) {
            say(ctx, text("line", history.name(entry.file()),
                    clickable(Component.literal(entry.file()), "/storynpcs history " + entry.file(), null),
                    WorldHistory.happened(entry.newest(), now)));
        }
        if (found.size() > MAX_LINES) say(ctx, text("more", found.size() - MAX_LINES));
        return found.size();
    }

    private static Component clickable(MutableComponent label, String command, Component hint) {
        return label.withStyle(style -> {
            var shown = style.withColor(ChatFormatting.GREEN)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command));
            return hint == null ? shown : shown.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, hint));
        });
    }

    /** One file, or all whose name has this in it. */
    private static int show(CommandContext<CommandSourceStack> ctx) {
        String file = StringArgumentType.getString(ctx, "file").trim();
        WorldHistory history = history(ctx);
        Optional<FileHistory.Entry> entry;
        try {
            entry = history.entry(file);
        } catch (IllegalArgumentException notAFile) {
            entry = Optional.empty();
        }
        if (entry.isEmpty()) return list(ctx, file);
        Instant now = Instant.now();
        say(ctx, text("versions", history.name(file), file, WorldHistory.happened(entry.get().newest(), now)));
        for (FileHistory.Version version : entry.get().versions()) {
            Component happened = WorldHistory.happened(version, now);
            if (version == entry.get().newest() && !entry.get().isDeleted()) {
                say(ctx, text("version_now", version.number(), happened));
            } else if (version.kind() == FileHistory.Kind.DELETED) {
                say(ctx, text("version", version.number(), happened, ""));
            } else {
                say(ctx, text("version", version.number(), happened, clickable(
                        text("restore"), "/storynpcs history restore " + version.number() + " " + file,
                        text("restore_hint"))));
            }
        }
        return entry.get().versions().size();
    }

    private static int restore(CommandContext<CommandSourceStack> ctx) {
        String file = StringArgumentType.getString(ctx, "file").trim();
        int version = IntegerArgumentType.getInteger(ctx, "version");
        WorldHistory history = history(ctx);
        try {
            if (history.entry(file).isEmpty()) {
                ctx.getSource().sendFailure(text("unknown", file));
                return 0;
            }
        } catch (IllegalArgumentException notAFile) {
            ctx.getSource().sendFailure(text("unknown", file));
            return 0;
        }
        var source = ctx.getSource();
        String actor = source.getEntity() instanceof ServerPlayer player ? "player:" + player.getUUID()
                : source.getEntity() == null ? "console" : "command";
        var outcome = history.restore(file, version, actor, 2);
        if (outcome.success()) source.sendSuccess(outcome::message, true);
        else source.sendFailure(outcome.message());
        return outcome.success() ? 1 : 0;
    }
}
