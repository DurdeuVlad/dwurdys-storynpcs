package com.storynpcs.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.admin.RuntimeTunables;
import com.storynpcs.config.IdListSetting;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.config.Setting;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.service.MutationRequest;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** {@code /storynpcs config}: shows and changes {@code storynpcs-server.toml} while the server runs. */
final class ConfigCommands {

    private static final String KEY = "command.storynpcs.config.";
    /** A section with more settings than this shows only what was changed, until somebody asks for it. */
    private static final int SHORT_SECTION = 10;

    private static final DynamicCommandExceptionType UNKNOWN_SETTING =
            new DynamicCommandExceptionType(name -> PlayerText.of(KEY + "unknown", name));
    private static final DynamicCommandExceptionType UNKNOWN_SECTION = new DynamicCommandExceptionType(
            name -> PlayerText.of(KEY + "unknown_section", name, String.join(", ", ServerSettings.sections())));

    private static final DynamicCommandExceptionType NO_LIST =
            new DynamicCommandExceptionType(name -> PlayerText.of(KEY + "no_list", name));

    private static final SuggestionProvider<CommandSourceStack> NAMES = (context, builder) ->
            SharedSuggestionProvider.suggest(ServerSettings.all().stream().map(Setting::name), builder);
    private static final SuggestionProvider<CommandSourceStack> SECTIONS = (context, builder) ->
            SharedSuggestionProvider.suggest(ServerSettings.sections(), builder);
    /** The value it has now, to change it, and the default. */
    private static final SuggestionProvider<CommandSourceStack> VALUES = (context, builder) -> {
        Setting<?> setting = setting(context);
        return SharedSuggestionProvider.suggest(!setting.choices().isEmpty() ? setting.choices()
                : List.of(value(context, setting), setting.defaultValue().toString()), builder);
    };

    private static final SuggestionProvider<CommandSourceStack> LISTS = (context, builder) ->
            SharedSuggestionProvider.suggest(ServerSettings.all().stream()
                    .filter(IdListSetting.class::isInstance).map(Setting::name), builder);
    private static final SuggestionProvider<CommandSourceStack> ENTRIES = (context, builder) ->
            SharedSuggestionProvider.suggest(list(context).get(), builder);

    private ConfigCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> create() {
        return Commands.literal("config").requires(Right.ADMIN::has)
                .executes(context -> list(context, ServerSettings.sections(), false))
                .then(Commands.literal("list")
                        .executes(context -> list(context, ServerSettings.sections(), true))
                        .then(Commands.argument("section", StringArgumentType.word()).suggests(SECTIONS)
                                .executes(context -> list(context, List.of(section(context)), true))))
                .then(Commands.literal("get")
                        .executes(context -> list(context, ServerSettings.sections(), true))
                        .then(Commands.argument("key", StringArgumentType.word()).suggests(NAMES)
                                .executes(ConfigCommands::get)))
                .then(Commands.literal("set")
                        .then(Commands.argument("key", StringArgumentType.word()).suggests(NAMES)
                                .then(Commands.argument("value", StringArgumentType.greedyString()).suggests(VALUES)
                                        .executes(context -> set(context, setting(context),
                                                StringArgumentType.getString(context, "value"))))))
                .then(Commands.literal("add")
                        .then(Commands.argument("key", StringArgumentType.word()).suggests(LISTS)
                                .then(Commands.argument("entry", StringArgumentType.greedyString())
                                        .executes(ConfigCommands::add))))
                .then(Commands.literal("remove")
                        .then(Commands.argument("key", StringArgumentType.word()).suggests(LISTS)
                                .then(Commands.argument("entry", StringArgumentType.greedyString()).suggests(ENTRIES)
                                        .executes(ConfigCommands::remove))))
                .then(Commands.literal("reset")
                        .then(Commands.argument("key", StringArgumentType.word()).suggests(NAMES)
                                .executes(context -> reset(context, setting(context)))));
    }

    private static Setting<?> setting(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        String name = StringArgumentType.getString(context, "key");
        return ServerSettings.find(name).orElseThrow(() -> UNKNOWN_SETTING.create(name));
    }

    private static IdListSetting list(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        if (setting(context) instanceof IdListSetting list) return list;
        throw NO_LIST.create(setting(context).name());
    }

    private static String section(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        String name = StringArgumentType.getString(context, "section");
        if (!ServerSettings.sections().contains(name)) throw UNKNOWN_SECTION.create(name);
        return name;
    }

    /** What counts right now. A tunable can have a value from an older version instead of the one in the file. */
    private static String value(CommandContext<CommandSourceStack> context, Setting<?> setting) {
        var mod = StoryNpcsAccess.mod(context.getSource().getLevel());
        String tunable = mod == null ? null : mod.getRuntimeTunables().snapshot().get(setting.name());
        return tunable != null ? tunable : setting.get().toString();
    }

    private static boolean isChanged(CommandContext<CommandSourceStack> context, Setting<?> setting) {
        return !value(context, setting).equals(setting.defaultValue().toString());
    }

    private static int list(CommandContext<CommandSourceStack> context, List<String> sections, boolean everything) {
        int shown = 0;
        for (String section : sections) {
            var settings = ServerSettings.all().stream().filter(setting -> setting.section().equals(section)).toList();
            var lines = everything || settings.size() <= SHORT_SECTION ? settings
                    : settings.stream().filter(setting -> isChanged(context, setting)).toList();
            say(context, PlayerText.of(ServerSettings.LANG + section).withStyle(ChatFormatting.GOLD));
            lines.forEach(setting -> say(context, line(context, setting)));
            if (lines.size() < settings.size()) {
                String all = "/storynpcs config list " + section;
                say(context, PlayerText.of(KEY + "more", settings.size() - lines.size(), all)
                        .withStyle(style -> style.withColor(ChatFormatting.GRAY)
                                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, all))));
            }
            shown += lines.size();
        }
        return shown;
    }

    private static Component line(CommandContext<CommandSourceStack> context, Setting<?> setting) {
        String value = value(context, setting);
        MutableComponent line = isChanged(context, setting)
                ? PlayerText.of(KEY + "line_changed", setting.name(), value, setting.defaultValue().toString())
                        .withStyle(ChatFormatting.YELLOW)
                : PlayerText.of(KEY + "line", setting.name(), value);
        return line.withStyle(style -> style
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, about(setting)))
                .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND,
                        "/storynpcs config set " + setting.name() + " " + value)));
    }

    /** Translators can say it in their language, as for the settings screen. */
    private static MutableComponent about(Setting<?> setting) {
        return Component.translatableWithFallback(ServerSettings.LANG + setting.name() + ".tooltip", setting.about());
    }

    private static int get(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        Setting<?> setting = setting(context);
        say(context, line(context, setting));
        say(context, about(setting));
        say(context, PlayerText.of(KEY + "allowed", setting.allowed(), setting.defaultValue().toString()));
        return 1;
    }

    private static <T> int reset(CommandContext<CommandSourceStack> context, Setting<T> setting) {
        return change(context, setting, setting.defaultValue());
    }

    private static <T> int set(CommandContext<CommandSourceStack> context, Setting<T> setting, String text) {
        var value = setting.parse(text);
        if (value.isEmpty()) {
            context.getSource().sendFailure(PlayerText.of(KEY + "not_allowed", setting.name(), setting.allowed(), text));
            return 0;
        }
        return change(context, setting, value.get());
    }

    private static int add(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        IdListSetting list = list(context);
        String text = StringArgumentType.getString(context, "entry");
        var entry = list.parse(text).filter(read -> read.size() == 1);
        if (entry.isEmpty()) {
            context.getSource().sendFailure(PlayerText.of(KEY + "not_allowed", list.name(), list.allowed(), text));
            return 0;
        }
        String id = entry.get().get(0);
        if (list.get().contains(id)) {
            context.getSource().sendFailure(PlayerText.of(KEY + "already_in", id, list.name()));
            return 0;
        }
        return change(context, list, list.with(id));
    }

    private static int remove(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        IdListSetting list = list(context);
        String entry = StringArgumentType.getString(context, "entry").trim();
        if (!list.get().contains(entry)) {
            context.getSource().sendFailure(PlayerText.of(KEY + "not_in", entry, list.name()));
            return 0;
        }
        return change(context, list, list.without(entry));
    }

    private static <T> int change(CommandContext<CommandSourceStack> context, Setting<T> setting, T value) {
        CommandSourceStack source = context.getSource();
        var open = StoryNpcsAccess.mod(source.getLevel());
        if (open != null) open.refreshSettings();
        String before = value(context, setting);
        if (setting == ServerSettings.SCRIPT_COMMAND_PERMISSION && value instanceof Long level
                && !source.hasPermission(level.intValue())) {
            // Or somebody could give themselves every right with a script.
            source.sendFailure(PlayerText.of(KEY + "above_own_level", setting.name()));
            return 0;
        }
        if (RuntimeTunables.keys().containsKey(setting.name())) {
            var mod = StoryNpcsAccess.mod(source.getLevel());
            var service = mod == null ? null : mod.getApplicationService();
            if (service == null) {
                source.sendFailure(PlayerText.of("command.storynpcs.service_unavailable"));
                return 0;
            }
            var result = service.mutateRuntimeTunables(new MutationRequest("config.mutate", "command",
                    "config.mutate", NamespacedId.of("storynpcs:config"), mod.getRuntimeTunables().revision(),
                    UUID.randomUUID(), Right.ADMIN.has(source) ? 2 : 0), Map.of(setting.name(), value.toString()));
            if (!result.applied()) {
                // The value itself is fine, so only the order of the distances can be wrong.
                source.sendFailure(setting.name().startsWith("sim.band.") ? PlayerText.of(KEY + "distances")
                        : PlayerText.of("command.storynpcs.config_set_rejected", result.formatReport(5)));
                return 0;
            }
        } else {
            setting.set(value);
        }
        source.sendSuccess(() -> PlayerText.of(KEY + "changed", setting.name(), value.toString(), before), true);
        return 1;
    }

    private static void say(CommandContext<CommandSourceStack> context, Component text) {
        context.getSource().sendSuccess(() -> text, false);
    }
}
