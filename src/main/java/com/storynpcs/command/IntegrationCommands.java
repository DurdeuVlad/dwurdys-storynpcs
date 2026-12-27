package com.storynpcs.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.command.StoryNpcsCommands.TargetArgument;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.integration.Integrations;
import com.storynpcs.integration.OutsideKind;
import com.storynpcs.integration.OutsideKind.Use;
import com.storynpcs.integration.OutsideMod;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.fml.ModList;

import java.util.Comparator;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** What conversations and quests can use of other mods: the list of it, and how to put it into a quest. */
final class IntegrationCommands {

    private static final String KEY = "command.storynpcs.integrations.";

    private static final DynamicCommandExceptionType UNKNOWN_KIND =
            new DynamicCommandExceptionType(id -> PlayerText.of(KEY + "unknown", id));

    private IntegrationCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> create() {
        return Commands.literal("integrations").requires(Right::hasAny)
                .executes(IntegrationCommands::list)
                .then(Commands.argument("kind", IdentifierArgument.id()).suggests(kinds(null))
                        .executes(IntegrationCommands::targets));
    }

    /** {@code mod <kind> <target> [number]}, behind the quest of {@code quest objective add} and {@code reward add}. */
    static LiteralArgumentBuilder<CommandSourceStack> kindOf(Use use, String number, Adder adder) {
        return kindOf(use, number, adder, last -> last);
    }

    /** @param more adds what may follow the number */
    static LiteralArgumentBuilder<CommandSourceStack> kindOf(Use use, String number, Adder adder,
            UnaryOperator<ArgumentBuilder<CommandSourceStack, ?>> more) {
        return Commands.literal("mod")
                .then(Commands.argument("kind", IdentifierArgument.id()).suggests(kinds(use))
                        .then(Commands.argument("target", TargetArgument.target()).suggests(TARGETS)
                                .executes(ctx -> adder.add(ctx, kind(ctx, use),
                                        StringArgumentType.getString(ctx, "target").trim(), 1))
                                .then(more.apply(Commands.argument(number, IntegerArgumentType.integer(1, 100000))
                                        .executes(ctx -> adder.add(ctx, kind(ctx, use),
                                                StringArgumentType.getString(ctx, "target").trim(),
                                                IntegerArgumentType.getInteger(ctx, number)))))));
    }

    @FunctionalInterface
    interface Adder {
        int add(CommandContext<CommandSourceStack> ctx, OutsideKind kind, String target, int number);
    }

    // ---- arguments ----

    private static Integrations mods(CommandContext<CommandSourceStack> ctx) {
        return StoryNpcsAccess.require(ctx.getSource().getLevel()).getIntegrations();
    }

    /** Kinds that work here; all of them for {@code use} null. */
    private static SuggestionProvider<CommandSourceStack> kinds(Use use) {
        return (ctx, builder) -> SharedSuggestionProvider.suggest(OutsideMod.allKinds()
                .filter(kind -> use == null || kind.canBe(use)).filter(mods(ctx)::works)
                .map(OutsideKind::id), builder);
    }

    private static final SuggestionProvider<CommandSourceStack> TARGETS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(OutsideMod.kind(IdentifierArgument.getId(ctx, "kind").toString())
                    .map(mods(ctx)::choices).orElse(List.of()).stream().map(EditorCatalog.Entry::id), builder);

    /** What NPCs can cast here. */
    static final SuggestionProvider<CommandSourceStack> SPELLS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(spells(ctx), builder);

    static Stream<String> spells(CommandContext<CommandSourceStack> ctx) {
        return OutsideMod.allKinds().filter(kind -> kind.canBe(Use.SPELL))
                .flatMap(kind -> mods(ctx).choices(kind).stream()).map(EditorCatalog.Entry::id);
    }

    static OutsideKind kind(CommandContext<CommandSourceStack> ctx, Use use) throws CommandSyntaxException {
        String id = IdentifierArgument.getId(ctx, "kind").toString();
        return OutsideMod.kind(id).filter(kind -> use == null || kind.canBe(use))
                .orElseThrow(() -> UNKNOWN_KIND.create(id));
    }

    // ---- answers ----

    private static int list(CommandContext<CommandSourceStack> ctx) {
        Integrations mods = mods(ctx);
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "header").withStyle(ChatFormatting.GOLD), false);
        for (OutsideMod mod : OutsideMod.values()) {
            Integrations.State state = mods.state(mod);
            ctx.getSource().sendSuccess(() -> describe(mod, state), false);
            if (state != Integrations.State.WORKS) continue;
            for (OutsideKind kind : mod.kinds()) ctx.getSource().sendSuccess(() -> describe(kind), false);
        }
        return 1;
    }

    private static MutableComponent describe(OutsideMod mod, Integrations.State state) {
        String version = ModList.get().getModContainerById(mod.modId())
                .map(found -> " " + found.getModInfo().getVersion()).orElse("");
        return switch (state) {
            case WORKS -> PlayerText.of(KEY + "works", mod.title() + version).withStyle(ChatFormatting.GREEN);
            case SWITCHED_OFF -> PlayerText.of(KEY + "off", mod.title() + version,
                    "/storynpcs config set " + mod.modId() + ".enabled true").withStyle(ChatFormatting.YELLOW);
            case NOT_INSTALLED -> PlayerText.of(KEY + "missing", mod.title()).withStyle(ChatFormatting.GRAY);
            case NOT_ON_THIS_MINECRAFT -> PlayerText.of(KEY + "not_here", mod.title() + version)
                    .withStyle(ChatFormatting.GRAY);
            case DOES_NOT_FIT -> PlayerText.of(KEY + "too_old", mod.title() + version, mod.needs())
                    .withStyle(ChatFormatting.RED);
        };
    }

    private static MutableComponent describe(OutsideKind kind) {
        String uses = kind.uses().stream().sorted(Comparator.naturalOrder())
                .map(use -> PlayerText.of(KEY + "use." + use.name().toLowerCase(java.util.Locale.ROOT)).getString())
                .collect(Collectors.joining(", "));
        String command = "/storynpcs integrations " + kind.id();
        return Component.literal("  ").append(Component.literal(kind.id()).withStyle(style -> style
                        .withColor(ChatFormatting.AQUA)
                        .withClickEvent(new ClickEvent.RunCommand(command))))
                .append(Component.literal("  " + uses).withStyle(ChatFormatting.GRAY));
    }

    private static int targets(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        OutsideKind kind = kind(ctx, null);
        List<EditorCatalog.Entry> choices = mods(ctx).choices(kind);
        if (choices.isEmpty()) {
            ctx.getSource().sendFailure(PlayerText.of(KEY + "nothing", kind.id()));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "targets",
                PlayerText.of(FormText.PREFIX + kind.formText()), kind.id()).withStyle(ChatFormatting.GOLD), false);
        for (EditorCatalog.Entry choice : choices) {
            ctx.getSource().sendSuccess(() -> Component.literal("  ").append(Component.literal(choice.id())
                            .withStyle(style -> style.withColor(ChatFormatting.AQUA).withClickEvent(
                                    new ClickEvent.CopyToClipboard(choice.id()))))
                    .append(Component.literal("  " + choice.label()).withStyle(ChatFormatting.GRAY)), false);
        }
        return choices.size();
    }
}
