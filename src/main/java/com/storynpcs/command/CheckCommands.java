package com.storynpcs.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.check.CheckBonus;
import com.storynpcs.domain.check.CheckShow;
import com.storynpcs.domain.check.DialogueCheck;
import com.storynpcs.domain.check.SkillCheck;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueEdge;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dialogue.DialogueNode;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.editor.world.EntryIds;
import com.storynpcs.network.StoryNpcsNetwork;
import com.storynpcs.network.WorldEditor;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.service.CheckRoll;
import com.storynpcs.service.CheckTag;
import com.storynpcs.service.SkillChecks;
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

import java.util.Comparator;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** {@code /storynpcs check}: everybody sees what they are good at; the rest makes skill checks without the editor. */
final class CheckCommands {

    private static final String KEY = "command.storynpcs.check.";

    private CheckCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> create(SuggestionProvider<CommandSourceStack> dialogues) {
        return Commands.literal("check").executes(CheckCommands::mine)
                .then(literal("list").executes(CheckCommands::list))
                .then(literal("info").then(check().executes(CheckCommands::info)))
                .then(literal("new").executes(CheckCommands::openNew))
                .then(literal("create").then(Commands.argument("name", StringArgumentType.greedyString())
                        .executes(CheckCommands::createCheck)))
                .then(literal("edit").then(check().executes(CheckCommands::openEditor)))
                .then(literal("delete").then(check().executes(CheckCommands::delete)))
                .then(literal("set").then(check().then(path().then(value(false)
                        .executes(ctx -> edit(ctx, check -> CheckPath.set(check, path(ctx), value(ctx))))))))
                .then(literal("add").then(check().then(path().then(value(true)
                        .executes(ctx -> edit(ctx, check -> CheckPath.add(check, path(ctx), value(ctx))))))))
                .then(literal("remove").then(check().then(path()
                        .executes(ctx -> edit(ctx, check -> CheckPath.remove(check, path(ctx)))))))
                .then(answer(dialogues))
                .then(literal("roll").then(Commands.argument("players", EntityArgument.players())
                        .then(check().then(Commands.argument("difficulty", IntegerArgumentType.integer(1, DialogueCheck.MAX_DIFFICULTY))
                                .executes(CheckCommands::roll)))))
                .then(literal("forget").then(Commands.argument("players", EntityArgument.players())
                        .executes(ctx -> forget(ctx, null))
                        .then(Commands.argument("dialogue_id", ResourceLocationArgument.id()).suggests(dialogues)
                                .executes(ctx -> forget(ctx, dialogueId(ctx))))));
    }

    /** Puts a check on an answer of a conversation, or takes it off. */
    private static LiteralArgumentBuilder<CommandSourceStack> answer(SuggestionProvider<CommandSourceStack> dialogues) {
        return Commands.literal("answer").requires(Right.DIALOGUES::has)
                .then(Commands.argument("dialogue_id", ResourceLocationArgument.id()).suggests(dialogues)
                        .then(Commands.argument("line", StringArgumentType.string()).suggests((ctx, builder) ->
                                        SharedSuggestionProvider.suggest(lines(ctx), builder))
                                .then(Commands.argument("answer", IntegerArgumentType.integer(1)).suggests((ctx, builder) ->
                                                SharedSuggestionProvider.suggest(answers(ctx), builder))
                                        .then(Commands.literal("off").executes(CheckCommands::takeOff))
                                        .then(Commands.literal("needs").then(check()
                                                .then(Commands.argument("difficulty", IntegerArgumentType.integer(1, DialogueCheck.MAX_DIFFICULTY))
                                                        .then(Commands.argument("fail_line", StringArgumentType.string()).suggests((ctx, builder) ->
                                                                        SharedSuggestionProvider.suggest(lines(ctx), builder))
                                                                .executes(CheckCommands::putOn))))))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> literal(String word) {
        return Commands.literal(word).requires(Right.CHECKS::has);
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> check() {
        return Commands.argument("check_id", ResourceLocationArgument.id()).suggests((ctx, builder) ->
                SharedSuggestionProvider.suggest(mod(ctx).getRegistry().getAllChecks().stream()
                        .map(check -> check.getId().toString()), builder));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> path() {
        return Commands.argument("path", StringArgumentType.word()).suggests((ctx, builder) ->
                SharedSuggestionProvider.suggest(CheckPath.suggest(mod(ctx).getRegistry().getCheck(id(ctx)).orElse(null),
                        builder.getRemaining()), builder));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> value(boolean adding) {
        return Commands.argument("value", StringArgumentType.greedyString()).suggests((ctx, builder) ->
                SharedSuggestionProvider.suggest(CheckPath.suggestValues(path(ctx), adding), builder));
    }

    // ---- helpers ----

    private static StoryNpcs mod(CommandContext<CommandSourceStack> ctx) {
        return StoryNpcsAccess.require(ctx.getSource().getLevel());
    }

    private static NamespacedId id(CommandContext<CommandSourceStack> ctx) {
        return NamespacedId.of(ResourceLocationArgument.getId(ctx, "check_id").toString());
    }

    private static NamespacedId dialogueId(CommandContext<CommandSourceStack> ctx) {
        return NamespacedId.of(ResourceLocationArgument.getId(ctx, "dialogue_id").toString());
    }

    private static String path(CommandContext<CommandSourceStack> ctx) { return StringArgumentType.getString(ctx, "path"); }

    private static String value(CommandContext<CommandSourceStack> ctx) { return StringArgumentType.getString(ctx, "value"); }

    /** Lines whose name needs quotes get them. */
    private static Stream<String> lines(CommandContext<CommandSourceStack> ctx) {
        return mod(ctx).getRegistry().getDialogue(dialogueId(ctx)).stream().flatMap(talk -> talk.getNodes().keySet().stream())
                .map(StringArgumentType::escapeIfRequired);
    }

    private static Stream<String> answers(CommandContext<CommandSourceStack> ctx) {
        return mod(ctx).getRegistry().getDialogue(dialogueId(ctx))
                .flatMap(talk -> talk.getNode(StringArgumentType.getString(ctx, "line"))).stream()
                .flatMap(line -> IntStream.rangeClosed(1, line.getOptions().size()).mapToObj(String::valueOf));
    }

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

    private static SkillCheck find(CommandContext<CommandSourceStack> ctx) {
        SkillCheck found = mod(ctx).getRegistry().getCheck(id(ctx)).orElse(null);
        if (found == null) fail(ctx, "unknown", id(ctx).toString());
        return found;
    }

    private static List<SkillCheck> all(CommandContext<CommandSourceStack> ctx) {
        return mod(ctx).getRegistry().getAllChecks().stream()
                .sorted(Comparator.comparing(SkillCheck::getName, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    private static PlayerProgression progress(CommandContext<CommandSourceStack> ctx, ServerPlayer player) {
        return mod(ctx).getProgressionRepository().getOrCreate(player.getUUID());
    }

    private static Component name(SkillCheck check) { return Component.literal(check.getName()).withStyle(style -> style.withColor(check.getColor())); }

    private static Component link(NamespacedId id) {
        String command = "/storynpcs check info " + id;
        return Component.literal(id.toString()).withStyle(style -> style.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command))));
    }

    private static String signed(int number) { return number < 0 ? String.valueOf(number) : "+" + number; }

    // ---- looking ----

    /** What the player has for each skill, and what it is made of. */
    private static int mine(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        if (!(ctx.getSource().getEntity() instanceof ServerPlayer player)) return list(ctx);
        if (!ServerSettings.CHECKS_ENABLED.get()) return fail(ctx, "turned_off");
        if (ServerSettings.CHECKS_SHOW.get() == CheckShow.NOTHING && !Right.CHECKS.has(ctx.getSource())) return fail(ctx, "kept_secret");
        List<SkillCheck> all = all(ctx);
        if (all.isEmpty()) return fail(ctx, "none");
        SkillChecks checks = mod(ctx).getApplicationService().getSkillChecks();
        for (SkillCheck check : all) {
            SkillChecks.Skill skill = checks.skillOf(progress(ctx, player), check.getId());
            MutableComponent parts = Component.empty().withStyle(ChatFormatting.GRAY);
            for (CheckTag.Part part : skill.parts()) {
                parts.append(parts.getSiblings().isEmpty() ? "" : ", ").append(part.name()).append(" " + signed(part.amount()));
            }
            say(ctx, skill.parts().isEmpty() ? "mine" : "mine_parts", skill.name().copy().withStyle(style -> style.withColor(skill.color())),
                    signed(skill.bonus()), parts);
        }
        return all.size();
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        List<SkillCheck> all = all(ctx);
        if (all.isEmpty()) return fail(ctx, "none");
        if (!ServerSettings.CHECKS_ENABLED.get()) say(ctx, "turned_off");
        all.forEach(check -> say(ctx, "row", name(check), link(check.getId()), check.getBonuses().size()));
        return all.size();
    }

    private static int info(CommandContext<CommandSourceStack> ctx) {
        SkillCheck check = find(ctx);
        if (check == null) return 0;
        say(ctx, "row", name(check), link(check.getId()), check.getBonuses().size());
        if (!check.getAbout().isBlank()) say(ctx, "about", check.getAbout());
        say(ctx, check.getDice().isEmpty() ? "dice_of_server" : "dice", check.diceOr(ServerSettings.checkDice()).toString());
        SkillChecks checks = mod(ctx).getApplicationService().getSkillChecks();
        for (int i = 0; i < check.getBonuses().size(); i++) {
            CheckBonus bonus = check.getBonuses().get(i);
            say(ctx, bonus.getFrom() == null ? "bonus" : "bonus_per", i + 1, signed(bonus.getAmount()), checks.nameOf(bonus),
                    bonus.getPer(), bonus.getMost() == 0 ? "-" : String.valueOf(bonus.getMost()), bonus.getConditions().size());
        }
        mod(ctx).getRegistry().getAllDialogues().forEach(talk -> talk.getNodes().values().forEach(line -> {
            for (int i = 0; i < line.getOptions().size(); i++) {
                DialogueCheck needed = line.getOptions().get(i).getCheck();
                if (needed != null && check.getId().equals(needed.getId())) {
                    say(ctx, "used_by", talk.getId().toString(), line.getId(), i + 1, needed.getDifficulty());
                }
            }
        }));
        return 1;
    }

    // ---- players ----

    /** @return how many made it, so that command blocks and functions can go on from there */
    private static int roll(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        SkillCheck check = find(ctx);
        if (check == null) return 0;
        int difficulty = IntegerArgumentType.getInteger(ctx, "difficulty");
        int passed = 0;
        for (ServerPlayer player : EntityArgument.getPlayers(ctx, "players")) {
            CheckRoll roll = mod(ctx).getApplicationService().getSkillChecks().roll(progress(ctx, player), check.getId(), difficulty);
            StoryNpcsNetwork.sendCheckRoll(player, roll);
            if (roll.passed()) passed++;
            done(ctx, roll.passed() ? "rolled_passed" : "rolled_failed", player.getDisplayName(), name(check), roll.total(), difficulty);
        }
        return passed;
    }

    private static int forget(CommandContext<CommandSourceStack> ctx, NamespacedId dialogueId) throws CommandSyntaxException {
        int forgotten = 0;
        for (ServerPlayer player : EntityArgument.getPlayers(ctx, "players")) {
            forgotten += mod(ctx).getApplicationService().getSkillChecks().forget(progress(ctx, player), dialogueId);
        }
        return forgotten == 0 ? fail(ctx, "nothing_to_forget") : done(ctx, "forgotten", forgotten) * forgotten;
    }

    // ---- answers ----

    private static int putOn(CommandContext<CommandSourceStack> ctx) {
        SkillCheck check = find(ctx);
        if (check == null) return 0;
        int difficulty = IntegerArgumentType.getInteger(ctx, "difficulty");
        String failLine = StringArgumentType.getString(ctx, "fail_line");
        return changeAnswer(ctx, answer -> {
            DialogueCheck needed = answer.getCheck() == null ? new DialogueCheck() : answer.getCheck();
            needed.setId(check.getId());
            needed.setDifficulty(difficulty);
            needed.setFailNodeId(failLine);
            answer.setCheck(needed);
        }) ? done(ctx, "answer_needs", IntegerArgumentType.getInteger(ctx, "answer"), StringArgumentType.getString(ctx, "line"),
                name(check), difficulty) : 0;
    }

    private static int takeOff(CommandContext<CommandSourceStack> ctx) {
        return changeAnswer(ctx, answer -> answer.setCheck(null))
                ? done(ctx, "answer_free", IntegerArgumentType.getInteger(ctx, "answer"), StringArgumentType.getString(ctx, "line")) : 0;
    }

    private static boolean changeAnswer(CommandContext<CommandSourceStack> ctx, java.util.function.Consumer<DialogueEdge> change) {
        NamespacedId dialogueId = dialogueId(ctx);
        DialogueGraph talk = mod(ctx).getRegistry().getDialogue(dialogueId).orElse(null);
        if (talk == null) return fail(ctx, "no_dialogue", dialogueId.toString()) != 0;
        String lineId = StringArgumentType.getString(ctx, "line");
        int number = IntegerArgumentType.getInteger(ctx, "answer");
        DialogueNode line = talk.getNode(lineId).orElse(null);
        if (line == null) return fail(ctx, "no_line", lineId) != 0;
        if (number > line.getOptions().size()) return fail(ctx, "no_answer", lineId, line.getOptions().size()) != 0;
        var service = mod(ctx).getApplicationService();
        var result = service.mutateDialogue(StoryNpcsCommands.commandMutationRequest(ctx, service, "dialogue", "mutate", dialogueId),
                copy -> change.accept(copy.getNode(lineId).orElseThrow().getOptions().get(number - 1)));
        if (!result.applied()) fail(ctx, "not_saved", result.formatReport(5));
        return result.applied();
    }

    // ---- the file ----

    /** One that helps a little more with every few levels, to change from there. */
    private static int createCheck(CommandContext<CommandSourceStack> ctx) {
        String name = StringArgumentType.getString(ctx, "name").trim();
        if (name.isEmpty() || name.length() > SkillCheck.MAX_NAME) return fail(ctx, "bad_name", SkillCheck.MAX_NAME);
        SkillCheck check = new SkillCheck(EntryIds.forName(name, "check",
                taken -> mod(ctx).getRegistry().getCheck(taken).isPresent()), name);
        return save(ctx, check) ? done(ctx, "created", name(check), link(check.getId()),
                "/storynpcs check add " + check.getId() + " bonuses 1 per 5 level") : 0;
    }

    private static int openNew(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        WorldEditor.openCheck(ctx.getSource().getPlayerOrException(), mod(ctx), null);
        return 1;
    }

    private static int openEditor(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        if (find(ctx) == null) return 0;
        WorldEditor.openCheck(player, mod(ctx), id(ctx));
        return 1;
    }

    private static int edit(CommandContext<CommandSourceStack> ctx, UnaryOperator<SkillCheck> change) {
        SkillCheck check = find(ctx);
        if (check == null) return 0;
        SkillCheck changed;
        try {
            changed = change.apply(check);
        } catch (IllegalArgumentException wrong) {
            return fail(ctx, "not_saved", String.valueOf(wrong.getMessage()));
        }
        if (!check.getId().equals(changed.getId())) return fail(ctx, "keeps_id");
        return save(ctx, changed) ? done(ctx, "changed", name(changed), path(ctx)) : 0;
    }

    private static boolean save(CommandContext<CommandSourceStack> ctx, SkillCheck check) {
        var service = mod(ctx).getApplicationService();
        var result = service.saveCheck(
                StoryNpcsCommands.commandMutationRequest(ctx, service, "check", "replace", check.getId()), check);
        if (!result.applied()) fail(ctx, "not_saved", result.formatReport(5));
        return result.applied();
    }

    private static int delete(CommandContext<CommandSourceStack> ctx) {
        SkillCheck check = find(ctx);
        if (check == null) return 0;
        var service = mod(ctx).getApplicationService();
        var result = service.deleteCheck(
                StoryNpcsCommands.commandMutationRequest(ctx, service, "check", "delete", check.getId()));
        return result.applied() ? done(ctx, "deleted", check.getName()) : fail(ctx, "not_saved", result.formatReport(5));
    }
}
