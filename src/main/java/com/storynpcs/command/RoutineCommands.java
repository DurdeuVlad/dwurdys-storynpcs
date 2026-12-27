package com.storynpcs.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.routine.Activity;
import com.storynpcs.domain.routine.GameClock;
import com.storynpcs.domain.routine.Routine;
import com.storynpcs.domain.routine.RoutineStep;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/** {@code /storynpcs npc routine}: what an NPC does when. */
final class RoutineCommands {

    private static final String KEY = "command.storynpcs.routine.";

    private RoutineCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> create(SuggestionProvider<CommandSourceStack> npcIds) {
        return Commands.literal("routine").requires(Right.NPCS::has)
                .then(Commands.literal("on").then(npc(npcIds).executes(ctx -> turn(ctx, true))))
                .then(Commands.literal("off").then(npc(npcIds).executes(ctx -> turn(ctx, false))))
                .then(Commands.literal("show").then(npc(npcIds).executes(RoutineCommands::show)))
                .then(Commands.literal("now").then(npc(npcIds).executes(RoutineCommands::now)))
                .then(Commands.literal("set").then(npc(npcIds).then(path().then(value(false)
                        .executes(ctx -> edit(ctx, day -> RoutinePath.set(day, path(ctx), value(ctx))))))))
                .then(Commands.literal("add").then(npc(npcIds).then(path().then(value(true)
                        .executes(ctx -> edit(ctx, day -> RoutinePath.add(day, path(ctx), value(ctx))))))))
                .then(Commands.literal("remove").then(npc(npcIds).then(path()
                        .executes(ctx -> edit(ctx, day -> RoutinePath.remove(day, path(ctx)))))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> npc(SuggestionProvider<CommandSourceStack> npcIds) {
        return Commands.argument("npc_id", ResourceLocationArgument.id()).suggests(npcIds);
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> path() {
        return Commands.argument("path", StringArgumentType.word()).suggests((ctx, builder) ->
                SharedSuggestionProvider.suggest(RoutinePath.suggest(StoryNpcsAccess.require(ctx.getSource().getLevel())
                        .getRegistry().getNpc(StoryNpcsCommands.getNamespacedId(ctx, "npc_id"))
                        .map(NpcDefinition::getRoutine).orElse(null), builder.getRemaining()), builder));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> value(boolean adding) {
        return Commands.argument("value", StringArgumentType.greedyString()).suggests((ctx, builder) ->
                SharedSuggestionProvider.suggest(RoutinePath.suggestValues(path(ctx), adding), builder));
    }

    private static String path(CommandContext<CommandSourceStack> ctx) { return StringArgumentType.getString(ctx, "path"); }

    /** Places to the half block, so that files read well. */
    private static String value(CommandContext<CommandSourceStack> ctx) {
        Vec3 at = ctx.getSource().getPosition();
        return RoutinePath.withPlace(StringArgumentType.getString(ctx, "value"), Math.floor(at.x) + 0.5,
                Math.round(at.y * 2) / 2.0, Math.floor(at.z) + 0.5, ctx.getSource().getRotation().y);
    }

    /** An NPC that has none yet gets a usual day. */
    private static int turn(CommandContext<CommandSourceStack> ctx, boolean on) {
        NpcDefinition npc = StoryNpcsCommands.requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        Routine day = npc.getRoutine();
        if (day == null && !on) return fail(ctx, "none", npc.getId().toString());
        if (day != null && day.isEnabled() == on) return fail(ctx, on ? "already_on" : "already_off", npc.getId().toString());
        int done = save(ctx, npc, changed -> {
            if (changed.getRoutine() == null) changed.setRoutine(Routine.usualDay());
            changed.getRoutine().setEnabled(on);
        }, on ? "on" : "off");
        if (done > 0 && on) show(ctx);
        return done;
    }

    private static int edit(CommandContext<CommandSourceStack> ctx, UnaryOperator<Routine> change) {
        NpcDefinition npc = StoryNpcsCommands.requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        Routine changed;
        try {
            changed = change.apply(npc.getRoutine());
        } catch (RuntimeException wrong) {
            return fail(ctx, "wrong", wrong.getMessage());
        }
        return save(ctx, npc, definition -> definition.setRoutine(changed), "changed");
    }

    private static int save(CommandContext<CommandSourceStack> ctx, NpcDefinition npc,
                            Consumer<NpcDefinition> change, String done) {
        var result = StoryNpcsCommands.mutateNpc(ctx, StoryNpcsAccess.require(ctx.getSource().getLevel())
                .getApplicationService(), npc.getId(), change::accept);
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed",
                    result.formatReport(5)));
            return 0;
        }
        StoryNpcsCommands.refreshLoadedEntities(ctx.getSource(), npc.getId());
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + done, npc.getId().toString()), true);
        return 1;
    }

    private static int show(CommandContext<CommandSourceStack> ctx) {
        NpcDefinition npc = StoryNpcsCommands.requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        Routine day = npc.getRoutine();
        if (day == null || day.getSteps().isEmpty()) return fail(ctx, "none", npc.getId().toString());
        say(ctx, day.isEnabled() ? "head" : "head_off", npc.getId().toString());
        for (int i = 0; i < day.getSteps().size(); i++) {
            RoutineStep step = day.getSteps().get(i);
            var place = step.getPlace();
            say(ctx, "step", i + 1, step.getAt(), activity(step.getActivity()), place == null ? PlayerText.of(KEY + "own_place")
                    : BlockPos.containing(place.x(), place.y(), place.z()).toShortString());
        }
        return day.getSteps().size();
    }

    /** What those of them that are loaded are doing, for authors who wonder why. */
    private static int now(CommandContext<CommandSourceStack> ctx) {
        NpcDefinition npc = StoryNpcsCommands.requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        if (npc.getRoutine() == null || !npc.getRoutine().isUsed()) return fail(ctx, "none", npc.getId().toString());
        if (!ServerSettings.ROUTINES_ENABLED.get()) return fail(ctx, "turned_off");
        var level = ctx.getSource().getLevel();
        long time = level.getDayTime();
        say(ctx, "clock", GameClock.show(time), Math.floorMod(Math.floorDiv(time, (long) GameClock.DAY), 7L) + 1);
        List<StoryNpcEntity> found = StoryNpcsCommands.loadedNpcs(level, npc.getId());
        if (found.isEmpty()) return fail(ctx, "not_loaded", npc.getId().toString());
        for (StoryNpcEntity one : found) {
            RoutineStep step = one.getRoutine().step();
            String where = one.blockPosition().toShortString();
            if (step == null) say(ctx, "now.waits", one.getName(), where);
            else say(ctx, one.getRoutine().isSettled() ? "now.there" : "now.on_the_way", one.getName(),
                    activity(step.getActivity()), step.getAt(), where);
        }
        return found.size();
    }

    private static Component activity(Activity activity) {
        return PlayerText.of("gui.storynpcs.npc_form.option.activity." + activity.name().toLowerCase(Locale.ROOT));
    }

    private static void say(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + key, args), false);
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendFailure(PlayerText.of(KEY + key, args));
        return 0;
    }
}
