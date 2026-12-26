package com.storynpcs.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.role.trainer.Lesson;
import com.storynpcs.domain.role.trainer.TrainerRole;
import com.storynpcs.integration.OutsideKind;
import com.storynpcs.integration.OutsideMod;
import com.storynpcs.item.Payment;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.runtime.quest.QuestText;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.Consumer;
import java.util.stream.Stream;

/** {@code /storynpcs npc lesson}: what trainers teach. */
final class LessonCommands {

    private static final String KEY = "command.storynpcs.lesson.";

    private LessonCommands() {}

    private static final SuggestionProvider<CommandSourceStack> LESSONS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(StoryNpcsAccess.require(ctx.getSource().getLevel()).getRegistry()
                    .getNpc(npcId(ctx)).map(NpcDefinition::getTrainer).stream()
                    .flatMap(trainer -> trainer.getLessons().stream()).map(Lesson::getId), builder);

    static LiteralArgumentBuilder<CommandSourceStack> create(SuggestionProvider<CommandSourceStack> npcIds) {
        var add = Commands.argument("npc_id", ResourceLocationArgument.id()).suggests(npcIds)
                .then(IntegrationCommands.kindOf(OutsideKind.Use.REWARD, "amount",
                        (ctx, kind, target, amount) -> add(ctx, kind, target, amount, null, 0),
                        amount -> amount.then(Commands.argument("price_item", ResourceLocationArgument.id())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggestResource(
                                        BuiltInRegistries.ITEM.keySet(), builder))
                                .then(Commands.argument("price", IntegerArgumentType.integer(1, 100_000))
                                        .executes(LessonCommands::addForPrice)))));
        return Commands.literal("lesson").requires(Right.NPCS::has)
                .then(Commands.literal("list").then(Commands.argument("npc_id", ResourceLocationArgument.id())
                        .suggests(npcIds).executes(LessonCommands::list)))
                .then(Commands.literal("add").then(add))
                .then(Commands.literal("remove").then(Commands.argument("npc_id", ResourceLocationArgument.id())
                        .suggests(npcIds).then(Commands.argument("lesson", StringArgumentType.word())
                                .suggests(LESSONS).executes(LessonCommands::remove))))
                .then(Commands.literal("reset").then(Commands.argument("npc_id", ResourceLocationArgument.id())
                        .suggests(npcIds).executes(ctx -> reset(ctx, null))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> reset(ctx, EntityArgument.getPlayer(ctx, "player"))))));
    }

    private static NamespacedId npcId(CommandContext<CommandSourceStack> ctx) {
        return NamespacedId.of(ResourceLocationArgument.getId(ctx, "npc_id").toString());
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        NpcDefinition npc = StoryNpcsCommands.requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        if (npc.getTrainer() == null || npc.getTrainer().getLessons().isEmpty()) {
            ctx.getSource().sendFailure(PlayerText.of(KEY + "none", npc.getId().toString()));
            return 0;
        }
        var mods = StoryNpcsAccess.require(ctx.getSource().getLevel()).getIntegrations();
        for (Lesson lesson : npc.getTrainer().getLessons()) {
            Component gives = OutsideMod.kind(lesson.getCustomType())
                    .<Component>map(kind -> QuestText.outsideReward(kind, lesson.getTarget(), lesson.getAmount(), mods))
                    .orElseGet(() -> Component.literal(lesson.getCustomType() + " " + lesson.getTarget()));
            ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "row", lesson.getId(), gives, Payment.amount(
                    ctx.getSource().registryAccess(), lesson.getPriceItem(), lesson.getPrice()),
                    lesson.getConditions().size()), false);
        }
        return npc.getTrainer().getLessons().size();
    }

    private static int addForPrice(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        var item = ResourceLocationArgument.getId(ctx, "price_item");
        if (!BuiltInRegistries.ITEM.containsKey(item)) {
            ctx.getSource().sendFailure(PlayerText.of(KEY + "unknown_item", item.toString()));
            return 0;
        }
        return add(ctx, IntegrationCommands.kind(ctx, OutsideKind.Use.REWARD),
                StringArgumentType.getString(ctx, "target").trim(), IntegerArgumentType.getInteger(ctx, "amount"),
                new ItemKind(NamespacedId.of(item.toString()), ""), IntegerArgumentType.getInteger(ctx, "price"));
    }

    private static int add(CommandContext<CommandSourceStack> ctx, OutsideKind kind, String target, int amount,
                           ItemKind priceItem, int price) {
        NpcDefinition npc = StoryNpcsCommands.requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        String id = TrainerRole.newId();
        Lesson lesson = new Lesson(id, kind.id(), target, amount);
        lesson.setPriceItem(priceItem);
        lesson.setPrice(price);
        if (!change(ctx, npc, changed -> {
            if (changed.getTrainer() == null) changed.setTrainer(new TrainerRole());
            changed.getTrainer().setLessons(Stream.concat(
                    changed.getTrainer().getLessons().stream(), Stream.of(lesson)).toList());
        })) return 0;
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "added", id, npc.getId().toString()), true);
        return 1;
    }

    private static int remove(CommandContext<CommandSourceStack> ctx) {
        NpcDefinition npc = StoryNpcsCommands.requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        String id = StringArgumentType.getString(ctx, "lesson");
        if (npc.getTrainer() == null || npc.getTrainer().lesson(id).isEmpty()) {
            ctx.getSource().sendFailure(PlayerText.of(KEY + "unknown", npc.getId().toString(), id));
            return 0;
        }
        if (!change(ctx, npc, changed -> changed.getTrainer().getLessons()
                .removeIf(lesson -> lesson.getId().equals(id)))) return 0;
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "removed", id, npc.getId().toString()), true);
        return 1;
    }

    private static boolean change(CommandContext<CommandSourceStack> ctx, NpcDefinition npc,
                                  Consumer<NpcDefinition> change) {
        var result = StoryNpcsCommands.mutateNpc(ctx, StoryNpcsAccess.require(ctx.getSource().getLevel())
                .getApplicationService(), npc.getId(), change);
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed",
                    result.formatReport(5)));
        }
        return !result.hasErrors();
    }

    private static int reset(CommandContext<CommandSourceStack> ctx, ServerPlayer target) {
        ServerPlayer player = StoryNpcsCommands.resolvePlayer(ctx, target);
        if (player == null) return 0;
        String npc = npcId(ctx).toString();
        if (!StoryNpcsAccess.require(ctx.getSource().getLevel()).getApplicationService()
                .forgetLessons(player.getUUID(), npcId(ctx))) {
            ctx.getSource().sendFailure(PlayerText.of(KEY + "had_none", player.getScoreboardName(), npc));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "reset", player.getScoreboardName(), npc), true);
        return 1;
    }
}
