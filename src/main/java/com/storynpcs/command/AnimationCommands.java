package com.storynpcs.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.animation.NpcAnimation;
import com.storynpcs.domain.animation.ReadyAnimations;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.network.ClientboundAnimationEditorPayload;
import com.storynpcs.permission.Right;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

/** {@code /storynpcs animation}: make, list and delete animations, and have NPCs play them. */
final class AnimationCommands {

    private static final SuggestionProvider<CommandSourceStack> OWN = (ctx, builder) ->
            SharedSuggestionProvider.suggest(mod(ctx).getRegistry().getAllAnimations().stream()
                    .map(animation -> animation.getId().toString()), builder);
    private static final SuggestionProvider<CommandSourceStack> ALL = (ctx, builder) ->
            SharedSuggestionProvider.suggest(Stream.concat(
                    mod(ctx).getRegistry().getAllAnimations().stream(), ReadyAnimations.list().stream())
                    .map(animation -> animation.getId().toString()).distinct(), builder);
    private static final SuggestionProvider<CommandSourceStack> NPCS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(mod(ctx).getRegistry().getAllNpcs().stream()
                    .map(npc -> npc.getId().toString()), builder);

    private AnimationCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("animation").requires(Right.NPCS::has)
                .executes(ctx -> open(ctx, null))
                .then(Commands.literal("edit")
                        .executes(ctx -> open(ctx, null))
                        .then(Commands.argument("animation", ResourceLocationArgument.id()).suggests(OWN)
                                .executes(ctx -> open(ctx, id(ctx, "animation")))))
                .then(Commands.literal("list").executes(AnimationCommands::list))
                .then(Commands.literal("delete")
                        .then(Commands.argument("animation", ResourceLocationArgument.id()).suggests(OWN)
                                .executes(AnimationCommands::delete)))
                .then(Commands.literal("play")
                        .then(Commands.argument("npc_id", ResourceLocationArgument.id()).suggests(NPCS)
                                .then(Commands.argument("animation", ResourceLocationArgument.id()).suggests(ALL)
                                        .executes(AnimationCommands::play))))
                .then(Commands.literal("stop")
                        .then(Commands.argument("npc_id", ResourceLocationArgument.id()).suggests(NPCS)
                                .executes(AnimationCommands::stop)));
    }

    private static StoryNpcs mod(CommandContext<CommandSourceStack> ctx) {
        return StoryNpcsAccess.require(ctx.getSource().getLevel());
    }

    private static NamespacedId id(CommandContext<CommandSourceStack> ctx, String argument) {
        return NamespacedId.of(ResourceLocationArgument.getId(ctx, argument).toString());
    }

    private static int open(CommandContext<CommandSourceStack> ctx, NamespacedId id) {
        if (!(ctx.getSource().getEntity() instanceof ServerPlayer player)) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.animation.players_only"));
            return 0;
        }
        if (id != null && mod(ctx).getRegistry().getAnimation(id).isEmpty()) return unknown(ctx, id);
        PacketDistributor.sendToPlayer(player, new ClientboundAnimationEditorPayload(id == null ? "" : id.toString()));
        return 1;
    }

    private static int unknown(CommandContext<CommandSourceStack> ctx, NamespacedId id) {
        ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.animation.unknown", id));
        return 0;
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        List<NpcAnimation> own = mod(ctx).getRegistry().getAllAnimations();
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.animation.list",
                own.size(), names(own), names(List.copyOf(ReadyAnimations.list()))), false);
        return own.size();
    }

    private static String names(List<NpcAnimation> animations) {
        return animations.isEmpty() ? "-" : String.join(", ",
                animations.stream().map(animation -> animation.getId().toString()).toList());
    }

    private static int delete(CommandContext<CommandSourceStack> ctx) {
        NamespacedId id = id(ctx, "animation");
        StoryNpcs mod = mod(ctx);
        if (mod.getRegistry().getAnimation(id).isEmpty()) return unknown(ctx, id);
        var result = mod.getApplicationService().deleteAnimation(StoryNpcsCommands.commandMutationRequest(
                ctx, mod.getApplicationService(), "animation", "delete", id));
        if (!result.applied()) {
            ctx.getSource().sendFailure(Component.literal(result.diagnostics().formatReport(3)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.animation.deleted", id), true);
        return 1;
    }

    private static int play(CommandContext<CommandSourceStack> ctx) {
        NamespacedId animation = id(ctx, "animation");
        if (mod(ctx).getRegistry().findAnimation(animation) == null) return unknown(ctx, animation);
        return tell(ctx, npc -> npc.playAnimation(animation), "command.storynpcs.animation.playing", animation);
    }

    private static int stop(CommandContext<CommandSourceStack> ctx) {
        return tell(ctx, npc -> {
            npc.stopAnimation();
            return true;
        }, "command.storynpcs.animation.stopped", null);
    }

    private static int tell(CommandContext<CommandSourceStack> ctx, Predicate<StoryNpcEntity> order,
                            String done, NamespacedId animation) {
        String npcId = id(ctx, "npc_id").toString();
        int count = 0;
        for (ServerLevel level : ctx.getSource().getServer().getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof StoryNpcEntity npc && npcId.equals(npc.getDefinitionId()) && order.test(npc)) {
                    count++;
                }
            }
        }
        if (count == 0) {
            ctx.getSource().sendFailure(Component.translatableEscape(
                    "command.storynpcs.no_live_entities_of_spawn_one", npcId));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape(done, npcId, animation), true);
        return count;
    }
}
