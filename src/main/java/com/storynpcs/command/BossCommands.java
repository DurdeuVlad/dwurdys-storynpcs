package com.storynpcs.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.boss.BossAttack;
import com.storynpcs.domain.boss.BossFight;
import com.storynpcs.domain.npc.DropLog;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.runtime.boss.BossBattle;
import com.storynpcs.runtime.boss.BossLog;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

/** {@code /storynpcs boss}: run a boss fight by hand, and change it without the editor. */
final class BossCommands {

    private static final String KEY = "command.storynpcs.boss.";

    private static final SuggestionProvider<CommandSourceStack> BOSSES = (ctx, builder) ->
            SharedSuggestionProvider.suggest(StoryNpcsAccess.require(ctx.getSource().getLevel()).getRegistry()
                    .getAllNpcs().stream().filter(npc -> npc.getBoss() != null && npc.getBoss().isEnabled())
                    .map(npc -> npc.getId().toString()), builder);

    private BossCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> build(SuggestionProvider<CommandSourceStack> npcIds) {
        return Commands.literal("boss").requires(source -> Right.BOSSES.has(source) || Right.NPCS.has(source))
                .then(Commands.literal("list").executes(BossCommands::list))
                .then(Commands.literal("attacks").then(boss().executes(BossCommands::attacks)))
                .then(Commands.literal("start").requires(Right.BOSSES::has)
                        .then(boss().executes(ctx -> run(ctx, BossBattle::begin, "started", "not_started"))))
                .then(Commands.literal("reset").requires(Right.BOSSES::has)
                        .then(boss().executes(ctx -> run(ctx, battle -> {
                            boolean running = battle.isRunning();
                            battle.startOver();
                            return running;
                        }, "reset", "not_running"))))
                .then(Commands.literal("phase").requires(Right.BOSSES::has)
                        .then(boss().then(Commands.argument("number", IntegerArgumentType.integer(1, BossFight.MAX_PHASES))
                                .executes(ctx -> run(ctx, battle -> battle.goTo(number(ctx)), "phase", "no_phase")))))
                .then(Commands.literal("attack").requires(Right.BOSSES::has)
                        .then(boss().then(Commands.argument("number", IntegerArgumentType.integer(1))
                                .executes(ctx -> run(ctx, battle -> battle.show(number(ctx)), "attack", "no_attack")))))
                .then(Commands.literal("log").requires(Right.BOSSES::has)
                        .then(Commands.argument("player", EntityArgument.player()).executes(BossCommands::logs)
                                .then(Commands.argument("npc_id", ResourceLocationArgument.id()).suggests(npcIds)
                                        .executes(BossCommands::log)
                                        .then(Commands.literal("defeats")
                                                .then(Commands.argument("times", IntegerArgumentType.integer(0))
                                                        .executes(BossCommands::setDefeats)))
                                        .then(Commands.literal("found").then(Commands.argument("item", StringArgumentType.greedyString())
                                                .suggests(BossCommands::suggestDrops).executes(BossCommands::addFound)))
                                        .then(Commands.literal("clear").executes(BossCommands::clearLog)))))
                .then(Commands.literal("edit").requires(Right.NPCS::has)
                        .then(Commands.argument("npc_id", ResourceLocationArgument.id()).suggests(npcIds)
                                .then(Commands.literal("on").executes(ctx -> edit(ctx, "enabled",
                                        boss -> BossPath.set(boss, "enabled", "true"))))
                                .then(Commands.literal("off").executes(ctx -> edit(ctx, "enabled",
                                        boss -> BossPath.set(boss, "enabled", "false"))))
                                .then(Commands.literal("set").then(path().then(value(false)
                                        .executes(ctx -> edit(ctx, path(ctx), boss -> BossPath.set(boss, path(ctx), value(ctx)))))))
                                .then(Commands.literal("add").then(path()
                                        .executes(ctx -> edit(ctx, path(ctx), boss -> BossPath.add(boss, path(ctx), "")))
                                        .then(value(true)
                                                .executes(ctx -> edit(ctx, path(ctx), boss -> BossPath.add(boss, path(ctx), value(ctx)))))))
                                .then(Commands.literal("remove").then(path()
                                        .executes(ctx -> edit(ctx, path(ctx), boss -> BossPath.remove(boss, path(ctx))))))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> boss() {
        return Commands.argument("npc_id", ResourceLocationArgument.id()).suggests(BOSSES);
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> path() {
        return Commands.argument("path", StringArgumentType.word()).suggests((ctx, builder) ->
                SharedSuggestionProvider.suggest(BossPath.suggest(StoryNpcsAccess.require(ctx.getSource().getLevel())
                        .getRegistry().getNpc(StoryNpcsCommands.getNamespacedId(ctx, "npc_id"))
                        .map(NpcDefinition::getBoss).orElse(null), builder.getRemaining()), builder));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> value(boolean adding) {
        return Commands.argument("value", StringArgumentType.greedyString()).suggests((ctx, builder) ->
                SharedSuggestionProvider.suggest(Stream.concat(BossPath.suggestValues(path(ctx), adding).stream(),
                        BossPath.takesSpell(path(ctx), adding)
                                ? IntegrationCommands.spells(ctx).map(id -> adding ? "spell " + id : id) : Stream.empty()),
                        builder));
    }

    private static String path(CommandContext<CommandSourceStack> ctx) { return StringArgumentType.getString(ctx, "path"); }

    private static String value(CommandContext<CommandSourceStack> ctx) { return StringArgumentType.getString(ctx, "value"); }

    private static int number(CommandContext<CommandSourceStack> ctx) { return IntegerArgumentType.getInteger(ctx, "number"); }

    // ---- what is in the world ----

    private static List<StoryNpcEntity> loaded(CommandContext<CommandSourceStack> ctx, Predicate<StoryNpcEntity> which) {
        List<StoryNpcEntity> found = new ArrayList<>();
        for (ServerLevel level : ctx.getSource().getServer().getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof StoryNpcEntity npc && npc.isAlive() && which.test(npc)) found.add(npc);
            }
        }
        return found;
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        List<StoryNpcEntity> bosses = loaded(ctx, npc -> npc.bossBattle().boss() != null);
        if (bosses.isEmpty()) {
            ctx.getSource().sendFailure(PlayerText.of(KEY + "none_loaded"));
            return 0;
        }
        for (StoryNpcEntity npc : bosses) {
            BossBattle battle = npc.bossBattle();
            Component state = npc.isHiddenDefeat() ? PlayerText.of(KEY + "defeated") : !battle.isRunning() ? PlayerText.of(KEY + "waits")
                    : PlayerText.of(KEY + "fights", battle.phaseNumber(), battle.players());
            ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "line", name(npc), npc.getDefinitionId(),
                    npc.getBlockX() + " " + npc.getBlockY() + " " + npc.getBlockZ(),
                    Math.round(npc.getHealth()), Math.round(npc.getMaxHealth()), state), false);
        }
        return bosses.size();
    }

    /** Also of a defeated boss, whose name is gone from the world until it comes back. */
    private static String name(StoryNpcEntity npc) {
        return npc.getState().getDisplayName(StoryNpcsAccess.require(npc).getRegistry())
                .orElseGet(() -> npc.getName().getString());
    }

    /** With the numbers that {@code boss attack} takes, and the paths that {@code boss edit} takes. */
    private static int attacks(CommandContext<CommandSourceStack> ctx) {
        NpcDefinition npc = StoryNpcsCommands.requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        BossFight boss = npc.getBoss();
        if (boss == null || !boss.isEnabled()) {
            ctx.getSource().sendFailure(PlayerText.of(KEY + "no_boss", npc.getId().toString()));
            return 0;
        }
        int count = 0;
        for (int phase = 0; phase < Math.max(1, boss.getPhases().size()); phase++) {
            if (boss.phase(phase) != null) {
                int number = phase + 1;
                String name = boss.phase(phase).getName();
                ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "phase_line", number, name == null ? "" : name), false);
            }
            int own = boss.phase(phase) == null ? 0 : boss.phase(phase).getAttacks().size();
            List<BossAttack> attacks = boss.attacksIn(phase);
            for (int i = 0; i < attacks.size(); i++) {
                String path = i < own ? "phases." + (phase + 1) + ".attacks." + (i + 1) : "attacks." + (i - own + 1);
                int number = i + 1;
                BossAttack attack = attacks.get(i);
                String what = attack.getSpell() != null ? attack.getSpell() : attack.getHelper();
                String type = attack.getType().name().toLowerCase(Locale.ROOT) + (what == null ? "" : " " + what);
                ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "attack_line", number, type, path), false);
                count++;
            }
        }
        return count;
    }

    private static int run(CommandContext<CommandSourceStack> ctx, Predicate<BossBattle> order, String done, String failed) {
        String id = StoryNpcsCommands.getNamespacedId(ctx, "npc_id").toString();
        List<StoryNpcEntity> there = loaded(ctx, npc -> id.equals(npc.getDefinitionId()));
        if (there.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.no_live_entities_of_spawn_one", id));
            return 0;
        }
        if (there.stream().allMatch(npc -> npc.bossBattle().boss() == null)) {
            ctx.getSource().sendFailure(PlayerText.of(KEY + "no_boss", id));
            return 0;
        }
        int count = 0;
        for (StoryNpcEntity npc : there) {
            if (order.test(npc.bossBattle())) count++;
        }
        if (count == 0) {
            ctx.getSource().sendFailure(PlayerText.of(KEY + failed, id));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + done, id), true);
        return count;
    }

    // ---- what players have beaten and found ----

    private static CompletableFuture<Suggestions> suggestDrops(CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder) {
        return SharedSuggestionProvider.suggest(Stream.concat(Stream.of("all"),
                StoryNpcsAccess.require(ctx.getSource().getLevel()).getRegistry()
                        .getNpc(StoryNpcsCommands.getNamespacedId(ctx, "npc_id")).stream()
                        .flatMap(npc -> DropLog.of(npc.getInventory()).stream()).map(DropLog.Slot::key)), builder);
    }

    private static int logs(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(ctx, "player");
        StoryNpcs mod = StoryNpcsAccess.require(ctx.getSource().getLevel());
        List<NpcDefinition> beaten = mod.getProgressionRepository().getOrCreate(player.getUUID()).beatenNpcs().stream()
                .flatMap(id -> mod.getRegistry().getNpc(id).stream())
                .sorted(Comparator.comparing(npc -> npc.getId().toString())).toList();
        if (beaten.isEmpty()) {
            ctx.getSource().sendFailure(PlayerText.of(KEY + "log.none", player.getName()));
            return 0;
        }
        beaten.forEach(npc -> tellLog(ctx, mod, player, npc));
        return beaten.size();
    }

    private static void tellLog(CommandContext<CommandSourceStack> ctx, StoryNpcs mod, ServerPlayer player, NpcDefinition npc) {
        int times = mod.getBossLog().defeats(player, npc.getId());
        List<DropLog.Slot> slots = DropLog.isBoss(npc) ? BossLog.slots(player, npc) : List.of();
        int found = DropLog.found(slots, mod.getProgressionRepository().getOrCreate(player.getUUID()).getBossDrops(npc.getId()));
        ctx.getSource().sendSuccess(() -> slots.isEmpty()
                ? PlayerText.of(KEY + "log.line", npc.getDisplay().getName(), npc.getId().toString(), times)
                : PlayerText.of(KEY + "log.line_drops", npc.getDisplay().getName(), npc.getId().toString(), times,
                        found, slots.size()), false);
    }

    private static int log(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(ctx, "player");
        NpcDefinition npc = StoryNpcsCommands.requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        StoryNpcs mod = StoryNpcsAccess.require(ctx.getSource().getLevel());
        tellLog(ctx, mod, player, npc);
        var found = mod.getProgressionRepository().getOrCreate(player.getUUID()).getBossDrops(npc.getId());
        if (DropLog.isBoss(npc)) {
            for (DropLog.Slot slot : BossLog.slots(player, npc)) {
                ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "log.item", slot.key(),
                        found.getOrDefault(slot.key(), 0), slot.chancePercent()), false);
            }
        }
        return Math.max(1, mod.getBossLog().defeats(player, npc.getId()));
    }

    private static int setDefeats(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(ctx, "player");
        NpcDefinition npc = StoryNpcsCommands.requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        int times = IntegerArgumentType.getInteger(ctx, "times");
        StoryNpcsAccess.require(ctx.getSource().getLevel()).getApplicationService()
                .setNpcDefeats(player.getUUID(), npc.getId(), times);
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "log.defeats", player.getName(),
                npc.getDisplay().getName(), times), true);
        return 1;
    }

    private static int addFound(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(ctx, "player");
        NpcDefinition npc = StoryNpcsCommands.requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        String wanted = StringArgumentType.getString(ctx, "item").trim();
        List<DropLog.Slot> slots = !DropLog.isBoss(npc) ? List.of() : BossLog.slots(player, npc).stream()
                .filter(slot -> wanted.equals("all") || slot.key().equals(wanted)).toList();
        if (slots.isEmpty()) {
            ctx.getSource().sendFailure(PlayerText.of(KEY + "log.no_item", npc.getDisplay().getName(), wanted));
            return 0;
        }
        var log = StoryNpcsAccess.require(ctx.getSource().getLevel()).getBossLog();
        slots.forEach(slot -> log.found(player, npc.getId(), slot.key(), 1));
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "log.found", player.getName(),
                npc.getDisplay().getName(), slots.size()), true);
        return slots.size();
    }

    private static int clearLog(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(ctx, "player");
        String id = StoryNpcsCommands.getNamespacedId(ctx, "npc_id").toString();
        StoryNpcsAccess.require(ctx.getSource().getLevel()).getApplicationService()
                .clearBossLog(player.getUUID(), StoryNpcsCommands.getNamespacedId(ctx, "npc_id"));
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "log.cleared", player.getName(), id), true);
        return 1;
    }

    // ---- the file ----

    private static int edit(CommandContext<CommandSourceStack> ctx, String path, UnaryOperator<BossFight> change) {
        NpcDefinition npc = StoryNpcsCommands.requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        BossFight changed;
        try {
            changed = change.apply(npc.getBoss());
        } catch (RuntimeException wrong) {
            ctx.getSource().sendFailure(PlayerText.of(KEY + "wrong", wrong.getMessage()));
            return 0;
        }
        var result = StoryNpcsCommands.mutateNpc(ctx, StoryNpcsAccess.require(ctx.getSource().getLevel()).getApplicationService(),
                npc.getId(), definition -> definition.setBoss(changed));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        StoryNpcsCommands.refreshLoadedEntities(ctx.getSource(), npc.getId());
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "changed", npc.getId().toString(), path), true);
        return 1;
    }
}
