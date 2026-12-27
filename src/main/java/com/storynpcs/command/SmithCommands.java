package com.storynpcs.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.role.smith.BlacksmithRole;
import com.storynpcs.domain.role.smith.UpgradeCost;
import com.storynpcs.domain.role.smith.UpgradeStep;
import com.storynpcs.item.GearUpgrade;
import com.storynpcs.item.Payment;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;

/** {@code /storynpcs npc smith}: what a blacksmith does and asks for. {@code /storynpcs gear}: the levels of items. */
final class SmithCommands {

    private static final String KEY = "command.storynpcs.smith.";

    private SmithCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> create(SuggestionProvider<CommandSourceStack> npcIds) {
        return Commands.literal("smith").requires(Right.NPCS::has)
                .then(Commands.literal("on").then(npc(npcIds).executes(ctx -> turn(ctx, true))))
                .then(Commands.literal("off").then(npc(npcIds).executes(ctx -> turn(ctx, false))))
                .then(Commands.literal("show").then(npc(npcIds).executes(SmithCommands::show)))
                .then(Commands.literal("set").then(npc(npcIds).then(path().then(value(false)
                        .executes(ctx -> edit(ctx, smith -> SmithPath.set(smith, path(ctx), value(ctx))))))))
                .then(Commands.literal("add").then(npc(npcIds).then(path().then(value(true)
                        .executes(ctx -> edit(ctx, smith -> SmithPath.add(smith, path(ctx), value(ctx))))))))
                .then(Commands.literal("remove").then(npc(npcIds).then(path()
                        .executes(ctx -> edit(ctx, smith -> SmithPath.remove(smith, path(ctx)))))));
    }

    static LiteralArgumentBuilder<CommandSourceStack> gear() {
        return Commands.literal("gear").requires(Right.PLAYERS::has)
                .then(Commands.literal("get").executes(ctx -> level(ctx, null))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> level(ctx, EntityArgument.getPlayer(ctx, "player")))))
                .then(Commands.literal("set").then(Commands.argument("players", EntityArgument.players())
                        .then(Commands.argument("level", IntegerArgumentType.integer(0, BlacksmithRole.MAX_LEVEL))
                                .executes(SmithCommands::setLevel))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> npc(
            SuggestionProvider<CommandSourceStack> npcIds) {
        return Commands.argument("npc_id", ResourceLocationArgument.id()).suggests(npcIds);
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> path() {
        return Commands.argument("path", StringArgumentType.word()).suggests((ctx, builder) ->
                SharedSuggestionProvider.suggest(SmithPath.suggest(StoryNpcsAccess.require(ctx.getSource().getLevel())
                        .getRegistry().getNpc(StoryNpcsCommands.getNamespacedId(ctx, "npc_id"))
                        .map(NpcDefinition::getBlacksmith).orElse(null), builder.getRemaining()), builder));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> value(boolean adding) {
        return Commands.argument("value", StringArgumentType.greedyString()).suggests((ctx, builder) ->
                SharedSuggestionProvider.suggest(SmithPath.suggestValues(path(ctx), adding), builder));
    }

    private static String path(CommandContext<CommandSourceStack> ctx) { return StringArgumentType.getString(ctx, "path"); }

    private static String value(CommandContext<CommandSourceStack> ctx) { return StringArgumentType.getString(ctx, "value"); }

    // ---- blacksmiths ----

    private static int turn(CommandContext<CommandSourceStack> ctx, boolean on) {
        NpcDefinition npc = StoryNpcsCommands.requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        if (on == (npc.getBlacksmith() != null)) return fail(ctx, on ? "already_on" : "none", npc.getId().toString());
        return save(ctx, npc, on ? new BlacksmithRole() : null, on ? "on" : "off");
    }

    /** An NPC that is no blacksmith yet becomes one. */
    private static int edit(CommandContext<CommandSourceStack> ctx, UnaryOperator<BlacksmithRole> change) {
        NpcDefinition npc = StoryNpcsCommands.requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        BlacksmithRole changed;
        try {
            changed = change.apply(npc.getBlacksmith() == null ? new BlacksmithRole() : npc.getBlacksmith());
        } catch (IllegalArgumentException wrong) {
            return fail(ctx, "wrong", wrong.getMessage());
        }
        return save(ctx, npc, changed, "changed");
    }

    private static int save(CommandContext<CommandSourceStack> ctx, NpcDefinition npc, @Nullable BlacksmithRole smith,
                            String done) {
        var result = StoryNpcsCommands.mutateNpc(ctx, StoryNpcsAccess.require(ctx.getSource().getLevel())
                .getApplicationService(), npc.getId(), changed -> changed.setBlacksmith(smith));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed",
                    result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + done, npc.getId().toString()), true);
        return 1;
    }

    private static int show(CommandContext<CommandSourceStack> ctx) {
        NpcDefinition npc = StoryNpcsCommands.requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        BlacksmithRole smith = npc.getBlacksmith();
        if (smith == null) return fail(ctx, "none", npc.getId().toString());
        var registries = ctx.getSource().registryAccess();
        String takes = smith.getTakes() == BlacksmithRole.Takes.CHOSEN ? String.join(", ", smith.getItems()) : lower(smith.getTakes());
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "head", npc.getId().toString(), takes,
                smith.getMaxLevel(), smith.getFailBonus()), false);
        if (smith.getProtection() != null) {
            ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "protection",
                    amounts(registries, List.of(smith.getProtection()))), false);
        }
        for (int i = 0; i < smith.getSteps().size(); i++) {
            UpgradeStep step = smith.getSteps().get(i);
            int number = i + 1;
            ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "step", number, step.getFrom(), step.getChance(),
                    lower(step.getOnFail()), amounts(registries, smith.costs(step, false)), step.getConditions().size()), false);
        }
        return smith.getSteps().size();
    }

    private static Component amounts(HolderLookup.Provider registries, List<UpgradeCost> costs) {
        if (costs.isEmpty()) return PlayerText.of("gui.storynpcs.smith.free");
        MutableComponent text = Component.empty();
        for (UpgradeCost cost : costs) {
            if (cost != costs.getFirst()) text.append(", ");
            text.append(Payment.amount(registries, cost.item(), cost.count()));
        }
        return text;
    }

    private static String lower(Enum<?> word) { return word.name().toLowerCase(Locale.ROOT); }

    private static int fail(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendFailure(PlayerText.of(KEY + key, args));
        return 0;
    }

    // ---- items ----

    private static int level(CommandContext<CommandSourceStack> ctx, @Nullable ServerPlayer target) {
        ServerPlayer player = StoryNpcsCommands.resolvePlayer(ctx, target);
        if (player == null) return 0;
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) return fail(ctx, "empty_hand", player.getScoreboardName());
        GearUpgrade upgrade = GearUpgrade.of(held);
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "level", player.getScoreboardName(),
                held.getDisplayName(), upgrade.level(), upgrade.failures()), false);
        return upgrade.level();
    }

    /** Of what the players hold; any item that does not stack, so that quests can have special ones. */
    private static int setLevel(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        int level = IntegerArgumentType.getInteger(ctx, "level");
        int done = 0;
        for (ServerPlayer player : EntityArgument.getPlayers(ctx, "players")) {
            ItemStack held = player.getMainHandItem();
            if (held.isEmpty() || held.getMaxStackSize() != 1) {
                fail(ctx, "empty_hand", player.getScoreboardName());
                continue;
            }
            new GearUpgrade(level, 0).putOn(held);
            ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "level_set", player.getScoreboardName(),
                    held.getDisplayName(), level), true);
            done++;
        }
        return done;
    }
}
