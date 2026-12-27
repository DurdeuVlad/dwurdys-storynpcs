package com.storynpcs.command;

import com.storynpcs.config.ServerSettings;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.faction.Faction;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.quest.QuestTime;
import com.storynpcs.network.StoryNpcsNetwork;
import com.storynpcs.integration.OutsideKind;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.service.DialogueView;
import com.storynpcs.service.QuestCompletionResult;
import com.storynpcs.service.StoryNpcsApplicationService;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.domain.role.follower.FollowerRole;
import com.storynpcs.domain.role.follower.FormationType;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.item.StoryNpcsItems;
import java.util.ArrayList;
import java.util.NoSuchElementException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.nio.file.Path;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public final class StoryNpcsCommands {

    private StoryNpcsCommands() {}

    /**
     * Resolves the mod instance from the executing command's level — every
     * handler's {@link CommandContext} carries a {@link CommandSourceStack}
     * bound to a loaded {@link net.minecraft.server.level.ServerLevel}, which
     * holds the mod handle installed at level load ({@link com.storynpcs.StoryNpcsAccess}).
     */
    private static StoryNpcs mod(CommandContext<CommandSourceStack> ctx) {
        return com.storynpcs.StoryNpcsAccess.require(ctx.getSource().getLevel());
    }

    /** Nullable variant for paths that degrade gracefully when the world isn't attached yet. */
    private static StoryNpcs modOrNull(CommandContext<CommandSourceStack> ctx) {
        return com.storynpcs.StoryNpcsAccess.mod(ctx.getSource().getLevel());
    }

    /**
     * Registry-backed tab-completion for definition IDs — admins should never have to
     * memorize or retype 'storynpcs:guard_captain'-style identifiers. Degrades to no
     * suggestions when the registry isn't available (unit tests, early boot).
     */
    private static SuggestionProvider<CommandSourceStack> idSuggestions(
            java.util.function.Function<DefinitionRegistry, java.util.stream.Stream<String>> extractor) {
        return (ctx, builder) -> {
            StoryNpcs mod = modOrNull(ctx);
            if (mod == null || mod.getRegistry() == null) {
                return builder.buildFuture();
            }
            // CommandSuggestionEngine filters tab-invalid tokens before matching.
            var candidates = CommandSuggestionEngine.suggest(
                    CommandSuggestionEngine.ArgKind.NPC_ID, builder.getRemaining(),
                    () -> extractor.apply(mod.getRegistry()).toList());
            return SharedSuggestionProvider.suggest(candidates, builder);
        };
    }

    private static final SuggestionProvider<CommandSourceStack> NPC_IDS =
            idSuggestions(reg -> reg.getAllNpcs().stream().map(n -> n.getId().toString()));
    private static final SuggestionProvider<CommandSourceStack> DIALOGUE_IDS =
            idSuggestions(reg -> reg.getAllDialogues().stream().map(d -> d.getId().toString()));
    private static final SuggestionProvider<CommandSourceStack> QUEST_IDS =
            idSuggestions(reg -> reg.getAllQuests().stream().map(q -> q.getId().toString()));
    private static final SuggestionProvider<CommandSourceStack> FACTION_IDS =
            idSuggestions(reg -> reg.getAllFactions().stream().map(f -> f.getId().toString()));

    /** Builds a chat component that runs or suggests a command on click, with a hover hint. */
    private static MutableComponent clickable(String text, String command, ClickEvent.Action action, String hover) {
        return Component.literal(text).withStyle(style -> style
                .withClickEvent(new ClickEvent(action, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(hover))));
    }

    public static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        var root = Commands.literal("storynpcs")
                .executes(StoryNpcsCommands::sendHelp)
                .then(Commands.literal("help").executes(StoryNpcsCommands::sendHelp))
                .then(Commands.literal("me")
                        .executes(ctx -> showStatus(ctx, null))
                        .then(Commands.argument("player", EntityArgument.player())
                                .requires(Right.PLAYERS::has)
                                .executes(ctx -> showStatus(ctx, EntityArgument.getPlayer(ctx, "player")))))
                .then(Commands.literal("reload")
                        .requires(Right.ADMIN::has)
                        .executes(StoryNpcsCommands::reload))
                .then(Commands.literal("quickstart")
                        .requires(Right.ADMIN::has)
                        .executes(StoryNpcsCommands::quickstart)
                        .then(Commands.literal("remove").executes(StoryNpcsCommands::removeQuickstart)))
                // Problem reports: one-command diagnostic bundle and in-game
                // feedback capture, no permission required.
                .then(reportCommand())
                .then(feedbackCommand())
                // The pre-1.0 spelling keeps working.
                .then(Commands.literal("beta")
                        .executes(StoryNpcsCommands::betaInfo)
                        .then(reportCommand())
                        .then(feedbackCommand()))
                // P6-3 transport: player-facing list + server-evaluated transfer
                .then(Commands.literal("transport")
                        .executes(StoryNpcsCommands::listTransports)
                        .then(Commands.literal("add")
                                .requires(Right.TRAVEL::has)
                                .then(Commands.argument("name", StringArgumentType.greedyString())
                                        .executes(StoryNpcsCommands::addTransport)))
                        .then(Commands.literal("remove")
                                .requires(Right.TRAVEL::has)
                                .then(Commands.argument("location_id", ResourceLocationArgument.id())
                                        .suggests((ctx, builder) -> net.minecraft.commands.SharedSuggestionProvider
                                                .suggest(mod(ctx).getRegistry().getAllTransportLocations().stream()
                                                        .map(place -> place.getId().toString()), builder))
                                        .executes(StoryNpcsCommands::removeTransport)))
                        .then(Commands.argument("location_id", ResourceLocationArgument.id())
                                .executes(StoryNpcsCommands::transport)))
                .then(partyCommands())
                .then(Commands.literal("rewards").executes(StoryNpcsCommands::openRewards))
                // The older words for a party, with the state of its quests.
                .then(Commands.literal("team")
                        .executes(StoryNpcsCommands::teamStatus)
                        .then(Commands.literal("create").executes(StoryNpcsCommands::teamCreate))
                        .then(partyInvite())
                        .then(partyAnswer("join", true))
                        .then(Commands.literal("leave").executes(party((party, player) -> party.leave(player))))
                        .then(partyMember("owner", false))
                        .then(Commands.literal("share")
                                .then(Commands.argument("faction_points", BoolArgumentType.bool())
                                        .executes(StoryNpcsCommands::teamShare))))
                // P8-1 templates: list + instantiate-into-NPC through saveNpc
                .then(Commands.literal("template")
                        .requires(Right.NPCS::has)
                        .then(Commands.literal("list").executes(StoryNpcsCommands::listTemplates))
                        .then(Commands.literal("apply")
                                .then(Commands.argument("template_id", ResourceLocationArgument.id())
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .executes(StoryNpcsCommands::applyTemplate))))
                        // P9-3 clone parity: capture a definition into a template,
                        // spawn a template directly, spawn a bounded grid.
                        .then(Commands.literal("capture")
                                .then(Commands.argument("template_id", ResourceLocationArgument.id())
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .executes(StoryNpcsCommands::captureTemplate))))
                        .then(Commands.literal("spawn")
                                .then(Commands.argument("template_id", ResourceLocationArgument.id())
                                        .executes(ctx -> spawnTemplate(ctx, null, null))
                                        .then(Commands.argument("pos", Vec3Argument.vec3())
                                                .executes(ctx -> spawnTemplate(ctx,
                                                        Vec3Argument.getVec3(ctx, "pos"), null))
                                                .then(Commands.argument("display_name", StringArgumentType.greedyString())
                                                        .executes(ctx -> spawnTemplate(ctx,
                                                                Vec3Argument.getVec3(ctx, "pos"),
                                                                StringArgumentType.getString(ctx, "display_name")))))))
                        .then(Commands.literal("grid")
                                .then(Commands.argument("template_id", ResourceLocationArgument.id())
                                        .then(Commands.argument("length", IntegerArgumentType.integer(1, 16))
                                                .then(Commands.argument("width", IntegerArgumentType.integer(1, 16))
                                                        .executes(ctx -> gridTemplate(ctx, null))
                                                        .then(Commands.argument("pos", Vec3Argument.vec3())
                                                                .executes(ctx -> gridTemplate(ctx,
                                                                        Vec3Argument.getVec3(ctx, "pos"))))))))
                        .then(Commands.literal("delete")
                                .then(Commands.argument("template_id", ResourceLocationArgument.id())
                                        .executes(StoryNpcsCommands::deleteTemplate))))
                // P8-1 spawners: list/info plus place/delete through canonical ops
                .then(Commands.literal("spawner")
                        .requires(Right.SPAWNS::has)
                        .then(Commands.literal("list").executes(StoryNpcsCommands::listSpawners))
                        .then(Commands.literal("info")
                                .then(Commands.argument("spawner_id", ResourceLocationArgument.id())
                                        .executes(StoryNpcsCommands::spawnerInfo)))
                        .then(Commands.literal("place")
                                .then(Commands.argument("spawner_id", ResourceLocationArgument.id())
                                        .then(Commands.argument("template_id", ResourceLocationArgument.id())
                                                .executes(StoryNpcsCommands::placeSpawner))))
                        .then(Commands.literal("delete")
                                .then(Commands.argument("spawner_id", ResourceLocationArgument.id())
                                        .executes(StoryNpcsCommands::deleteSpawner))))
                // P8-3 world tools: typed defs, preview-then-confirm activation
                .then(Commands.literal("worldtool")
                        .requires(Right.ADMIN::has)
                        .then(Commands.literal("list").executes(StoryNpcsCommands::listWorldTools))
                        .then(Commands.literal("show")
                                .then(Commands.argument("tool_id", ResourceLocationArgument.id())
                                        .executes(StoryNpcsCommands::showWorldTool)))
                        .then(Commands.literal("activate")
                                .then(Commands.argument("tool_id", ResourceLocationArgument.id())
                                        .then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                                                .executes(ctx -> activateWorldTool(ctx,
                                                        ResourceLocationArgument.getId(ctx, "tool_id"),
                                                        net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(ctx, "pos")))))))
                // P8-4 recipes: carpentry defs, canonical delete, matcher dry-run
                .then(Commands.literal("recipe")
                        .requires(Right.RECIPES::has)
                        .then(Commands.literal("list").executes(StoryNpcsCommands::listRecipes))
                        .then(Commands.literal("info")
                                .then(Commands.argument("recipe_id", ResourceLocationArgument.id())
                                        .executes(StoryNpcsCommands::recipeInfo)))
                        .then(Commands.literal("delete")
                                .then(Commands.argument("recipe_id", ResourceLocationArgument.id())
                                        .executes(StoryNpcsCommands::deleteRecipe))))
                // P8-5 scenes/transforms/natural spawns/links/timers
                .then(Commands.literal("scene")
                        .requires(Right.SCENES::has)
                        .then(Commands.literal("list").executes(StoryNpcsCommands::listScenes))
                        .then(Commands.literal("info")
                                .then(Commands.argument("scene_id", ResourceLocationArgument.id())
                                        .executes(StoryNpcsCommands::sceneInfo)))
                        .then(Commands.literal("start")
                                .then(Commands.argument("scene_id", ResourceLocationArgument.id())
                                        .executes(StoryNpcsCommands::startScene)
                                        .then(Commands.literal("for").then(Commands.argument("players", EntityArgument.players())
                                                .executes(ctx -> startScene(ctx, EntityArgument.getPlayers(ctx, "players")))))))
                        .then(SceneCameraCommands.create())
                        .then(SceneCameraCommands.skip())
                        .then(Commands.literal("cancel")
                                .then(Commands.argument("scene_id", ResourceLocationArgument.id())
                                        .executes(StoryNpcsCommands::cancelScene)))
                        .then(Commands.literal("cancelall")
                                .executes(StoryNpcsCommands::cancelAllScenes))
                        .then(Commands.literal("delete")
                                .then(Commands.argument("scene_id", ResourceLocationArgument.id())
                                        .executes(StoryNpcsCommands::deleteScene))))
                .then(Commands.literal("transform")
                        .requires(Right.NPCS::has)
                        .then(Commands.literal("list").executes(StoryNpcsCommands::listTransforms))
                        .then(Commands.literal("apply")
                                .then(Commands.argument("rule_id", ResourceLocationArgument.id())
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .executes(StoryNpcsCommands::applyTransform))))
                        .then(Commands.literal("delete")
                                .then(Commands.argument("rule_id", ResourceLocationArgument.id())
                                        .executes(StoryNpcsCommands::deleteTransform))))
                .then(Commands.literal("naturalspawn")
                        .requires(Right.SPAWNS::has)
                        .then(Commands.literal("list").executes(StoryNpcsCommands::listNaturalSpawns))
                        .then(Commands.literal("delete")
                                .then(Commands.argument("rule_id", ResourceLocationArgument.id())
                                        .executes(StoryNpcsCommands::deleteNaturalSpawn))))
                .then(RegionCommands.create())
                .then(EventCommands.create())
                .then(LevelCommands.create(NPC_IDS))
                .then(BoardCommands.create())
                .then(DungeonCommands.create())
                .then(SiteCommands.create())
                .then(TitleCommands.create())
                .then(CheckCommands.create(DIALOGUE_IDS))
                .then(SmithCommands.gear())
                .then(CoinCommands.create())
                .then(AuctionCommands.create())
                .then(RankingCommands.create())
                .then(ConfigCommands.create())
                .then(IntegrationCommands.create())
                // P9-4 remote admin ops (target SPacketRemote*) — entity-uuid
                // targets, loaded+same-level guard, audited.
                .then(Commands.literal("remote")
                        .requires(Right.NPCS::has)
                        .then(Commands.literal("list")
                                .executes(ctx -> remoteList(ctx, 64))
                                .then(Commands.argument("radius", IntegerArgumentType.integer(1, 256))
                                        .executes(ctx -> remoteList(ctx,
                                                IntegerArgumentType.getInteger(ctx, "radius")))))
                        .then(Commands.literal("freeze")
                                .then(Commands.argument("entity_uuid", net.minecraft.commands.arguments.UuidArgument.uuid())
                                        .executes(StoryNpcsCommands::remoteFreeze)))
                        .then(Commands.literal("delete")
                                .then(Commands.argument("entity_uuid", net.minecraft.commands.arguments.UuidArgument.uuid())
                                        .executes(StoryNpcsCommands::remoteDelete)))
                        .then(Commands.literal("reset")
                                .then(Commands.argument("entity_uuid", net.minecraft.commands.arguments.UuidArgument.uuid())
                                        .executes(StoryNpcsCommands::remoteReset)))
                        .then(Commands.literal("tp")
                                .then(Commands.argument("entity_uuid", net.minecraft.commands.arguments.UuidArgument.uuid())
                                        .executes(StoryNpcsCommands::remoteTeleport))))
                // P9-4 player-data administration (target SPacketPlayerData*) —
                // SELF scope for own data, ADMIN (perm 2) for cross-player.
                .then(Commands.literal("playerdata")
                        .then(Commands.literal("read")
                                .executes(ctx -> playerDataRead(ctx, null))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(ctx -> playerDataRead(ctx,
                                                EntityArgument.getPlayer(ctx, "player")))))
                        .then(Commands.literal("clear")
                                .executes(ctx -> playerDataClear(ctx, null))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(ctx -> playerDataClear(ctx,
                                                EntityArgument.getPlayer(ctx, "player"))))))
                // P8-6 custom-GUI/overlay surfaces
                .then(Commands.literal("layout")
                        .requires(Right.ADMIN::has)
                        .then(Commands.literal("list").executes(StoryNpcsCommands::listGuiLayouts))
                        .then(Commands.literal("show")
                                .then(Commands.argument("layout_id", ResourceLocationArgument.id())
                                        .executes(StoryNpcsCommands::showGuiLayout)))
                        .then(Commands.literal("preview")
                                .then(Commands.argument("layout_id", ResourceLocationArgument.id())
                                        .executes(StoryNpcsCommands::previewGuiLayout)))
                        .then(Commands.literal("open")
                                .then(Commands.argument("layout_id", ResourceLocationArgument.id())
                                        .executes(StoryNpcsCommands::openGuiLayout)
                                        .then(Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player())
                                                .executes(StoryNpcsCommands::openGuiLayoutFor))))
                        .then(Commands.literal("delete")
                                .then(Commands.argument("layout_id", ResourceLocationArgument.id())
                                        .executes(StoryNpcsCommands::deleteGuiLayout))))
                .then(Commands.literal("preset")
                        .requires(Right.ADMIN::has)
                        .then(Commands.literal("list").executes(StoryNpcsCommands::listModelPresets))
                        .then(Commands.literal("show")
                                .then(Commands.argument("preset_id", ResourceLocationArgument.id())
                                        .executes(StoryNpcsCommands::showModelPreset)))
                        .then(Commands.literal("delete")
                                .then(Commands.argument("preset_id", ResourceLocationArgument.id())
                                        .executes(StoryNpcsCommands::deleteModelPreset))))
                .then(Commands.literal("overlay")
                        .requires(Right.ADMIN::has)
                        .then(Commands.literal("list").executes(StoryNpcsCommands::listOverlays))
                        .then(Commands.literal("show")
                                .then(Commands.argument("layout_id", ResourceLocationArgument.id())
                                        .then(Commands.argument("element_name", StringArgumentType.word())
                                                .then(Commands.argument("duration_ticks", IntegerArgumentType.integer(1))
                                                        .executes(StoryNpcsCommands::showOverlay))))))
                // P9-2/#84: script host administration — list/info/reload/trigger
                // (target `/noppes script reload|trigger` equivalents), plus
                // quarantine recovery for ops.
                .then(AnimationCommands.build())
                .then(BossCommands.build(NPC_IDS))
                .then(HistoryCommands.build())
                .then(Commands.literal("script")
                        .requires(Right.ADMIN::has)
                        .then(Commands.literal("list").executes(StoryNpcsCommands::listScripts))
                        .then(Commands.literal("info")
                                .then(Commands.argument("script_id", ResourceLocationArgument.id())
                                        .executes(StoryNpcsCommands::scriptInfo)))
                        .then(Commands.literal("reload")
                                .executes(StoryNpcsCommands::reloadScripts))
                        .then(Commands.literal("trigger")
                                .then(Commands.argument("script_id", ResourceLocationArgument.id())
                                        .then(Commands.argument("hook", StringArgumentType.word())
                                                .suggests(StoryNpcsCommands::suggestScriptHooks)
                                                .executes(ctx -> triggerScript(ctx, null))
                                                .then(Commands.argument("args", StringArgumentType.greedyString())
                                                        .executes(ctx -> triggerScript(ctx,
                                                                StringArgumentType.getString(ctx, "args")))))))
                        .then(Commands.literal("unquarantine")
                                .then(Commands.argument("script_id", ResourceLocationArgument.id())
                                        .executes(StoryNpcsCommands::unquarantineScript))))
                .then(Commands.literal("link")
                        .requires(Right.NPCS::has)
                        .then(Commands.argument("actor_uuid", StringArgumentType.word())
                                .then(Commands.argument("target_uuid", StringArgumentType.word())
                                        .executes(StoryNpcsCommands::linkNpc))))
                .then(Commands.literal("unlink")
                        .requires(Right.NPCS::has)
                        .then(Commands.argument("actor_uuid", StringArgumentType.word())
                                .executes(StoryNpcsCommands::unlinkNpc)))
                .then(Commands.literal("timer")
                        .requires(Right.SCENES::has)
                        .then(Commands.literal("list").executes(StoryNpcsCommands::listTimers))
                        .then(Commands.literal("schedule")
                                .then(Commands.argument("actor_uuid", StringArgumentType.word())
                                        .then(Commands.argument("delay_ticks", IntegerArgumentType.integer(1))
                                                .then(Commands.argument("period_ticks", IntegerArgumentType.integer(1))
                                                        .then(Commands.argument("event_id", StringArgumentType.word())
                                                                .executes(StoryNpcsCommands::scheduleTimer))))))
                        .then(Commands.literal("cancel")
                                .then(Commands.argument("timer_id", StringArgumentType.word())
                                        .executes(StoryNpcsCommands::cancelTimer))))
                // P11-1 import: dry-run by default; `apply` executes with rollback
                .then(Commands.literal("import")
                        .requires(Right.ADMIN::has)
                        .then(Commands.argument("package", StringArgumentType.word())
                                .suggests(StoryNpcsCommands::suggestImports)
                                .executes(ctx -> runImport(ctx, "skip", true))
                                .then(Commands.literal("apply")
                                        .executes(ctx -> runImport(ctx, "skip", false)))
                                .then(Commands.argument("policy", StringArgumentType.word())
                                        .suggests((ctx, sb) -> sb.suggest("skip").suggest("fail")
                                                .suggest("replace").suggest("rename").buildFuture())
                                        .executes(ctx -> runImport(ctx,
                                                StringArgumentType.getString(ctx, "policy"), true))
                                        .then(Commands.literal("apply")
                                                .executes(ctx -> runImport(ctx,
                                                        StringArgumentType.getString(ctx, "policy"), false))))))
                // P2-2 store manifest: live view of the 18-store persistence map
                .then(Commands.literal("stores")
                        .requires(Right.ADMIN::has)
                        .executes(StoryNpcsCommands::listStores))
                // P10-2 authoring: validate + canonically apply a patch plan
                .then(Commands.literal("author")
                        .requires(Right.ADMIN::has)
                        .then(Commands.literal("validate")
                                .then(Commands.argument("plan", StringArgumentType.word())
                                        .executes(StoryNpcsCommands::validatePatchPlan)))
                        .then(Commands.literal("apply")
                                .then(Commands.argument("plan", StringArgumentType.word())
                                        .executes(StoryNpcsCommands::applyPatchPlan))))
                // NPC commands
                .then(Commands.literal("npc")
                        .requires(Right.NPCS::has)
                        .executes(StoryNpcsCommands::sendNpcHelp)
                        .then(Commands.literal("list").executes(StoryNpcsCommands::listNpcs))
                        .then(LessonCommands.create(NPC_IDS))
                        .then(SmithCommands.create(NPC_IDS))
                        .then(RoutineCommands.create(NPC_IDS))
                        .then(AuctionCommands.npc(NPC_IDS))
                        .then(Commands.literal("gift")
                                .requires(Right.NPCS::has)
                                .then(Commands.literal("reset")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .executes(ctx -> resetGift(ctx, null))
                                                .then(Commands.argument("player", EntityArgument.player())
                                                        .executes(ctx -> resetGift(ctx,
                                                                EntityArgument.getPlayer(ctx, "player")))))))
                        .then(Commands.literal("info")
                                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                        .suggests(NPC_IDS)
                                        .executes(StoryNpcsCommands::infoNpc)))
                        .then(Commands.literal("create")
                                .requires(Right.NPCS::has)
                                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                        .executes(ctx -> createNpc(ctx, null))
                                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                                .executes(ctx -> createNpc(ctx, StringArgumentType.getString(ctx, "name"))))))
                        .then(Commands.literal("edit")
                                .requires(source -> Right.NPCS.has(source) && source.isPlayer())
                                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                        .suggests(NPC_IDS)
                                        .executes(StoryNpcsCommands::editNpc)))
                        .then(Commands.literal("spawn")
                                .requires(Right.NPCS::has)
                                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                        .suggests(NPC_IDS)
                                        .executes(ctx -> spawnNpc(ctx, null))
                                        .then(Commands.argument("pos", Vec3Argument.vec3())
                                                .executes(ctx -> spawnNpc(ctx, Vec3Argument.getVec3(ctx, "pos"))))))
                        .then(Commands.literal("fake")
                                .requires(Right.NPCS::has)
                                .then(Commands.argument("entity_type", ResourceLocationArgument.id())
                                        .suggests(net.minecraft.commands.synchronization.SuggestionProviders.SUMMONABLE_ENTITIES)
                                        .executes(StoryNpcsCommands::spawnFakeLiving)))
                        .then(Commands.literal("despawn")
                                .requires(Right.NPCS::has)
                                .executes(ctx -> despawnNpc(ctx, null, 128.0))
                                .then(Commands.literal("all")
                                        .executes(ctx -> despawnNpc(ctx, null, 256.0))
                                        .then(Commands.argument("radius", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(1.0, 512.0))
                                                .executes(ctx -> despawnNpc(ctx, null, com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "radius")))))
                                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                        .suggests(NPC_IDS)
                                        .executes(ctx -> despawnNpc(ctx, ResourceLocationArgument.getId(ctx, "npc_id"), 128.0))
                                        .then(Commands.argument("radius", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(1.0, 512.0))
                                                .executes(ctx -> despawnNpc(ctx,
                                                        ResourceLocationArgument.getId(ctx, "npc_id"),
                                                        com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "radius"))))))
                        .then(Commands.literal("teleport")
                                .requires(Right.NPCS::has)
                                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                        .suggests(NPC_IDS)
                                        .then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                                                .executes(ctx -> teleportNpc(ctx,
                                                        ResourceLocationArgument.getId(ctx, "npc_id"),
                                                        net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(ctx, "pos"))))))
                        // P9-3: reset start/home position + respawn parity
                        .then(Commands.literal("home")
                                .requires(Right.NPCS::has)
                                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                        .suggests(NPC_IDS)
                                        .executes(StoryNpcsCommands::setNpcHome)))
                        .then(Commands.literal("respawn")
                                .requires(Right.NPCS::has)
                                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                        .suggests(NPC_IDS)
                                        .executes(StoryNpcsCommands::respawnNpc)))
                        .then(Commands.literal("path")
                                .requires(Right.NPCS::has)
                                .then(Commands.literal("list")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .executes(ctx -> pathList(ctx, ResourceLocationArgument.getId(ctx, "npc_id")))))
                                .then(Commands.literal("add")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                                                        .executes(ctx -> pathMutate(ctx,
                                                                ResourceLocationArgument.getId(ctx, "npc_id"),
                                                                net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(ctx, "pos"),
                                                                PathOp.ADD, -1, null)))))
                                .then(Commands.literal("move")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .then(Commands.argument("index", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0))
                                                        .then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                                                                .executes(ctx -> pathMutate(ctx,
                                                                        ResourceLocationArgument.getId(ctx, "npc_id"),
                                                                        net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(ctx, "pos"),
                                                                        PathOp.MOVE,
                                                                        com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "index"),
                                                                        null))))))
                                .then(Commands.literal("delete")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .then(Commands.argument("index", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0))
                                                        .executes(ctx -> pathMutate(ctx,
                                                                ResourceLocationArgument.getId(ctx, "npc_id"),
                                                                null, PathOp.DELETE,
                                                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "index"),
                                                                null)))))
                                .then(Commands.literal("mode")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .then(Commands.argument("value", StringArgumentType.string())
                                                        .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                                                                java.util.List.of("loop", "ping_pong", "once"), b))
                                                        .executes(ctx -> pathMutate(ctx,
                                                                ResourceLocationArgument.getId(ctx, "npc_id"),
                                                                null, PathOp.MODE, -1,
                                                                StringArgumentType.getString(ctx, "value"))))))
                                .then(Commands.literal("clear")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .executes(ctx -> pathMutate(ctx,
                                                        ResourceLocationArgument.getId(ctx, "npc_id"),
                                                        null, PathOp.CLEAR, -1, null)))))
                        .then(Commands.literal("set")
                                .requires(Right.NPCS::has)
                                .then(Commands.literal("name")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .then(Commands.literal("random")
                                                        .then(Commands.argument("culture", ResourceLocationArgument.id())
                                                                .suggests((ctx, builder) -> {
                                                                    var mod = mod(ctx);
                                                                    var server = ctx.getSource().getServer();
                                                                    var svc = mod != null && server != null
                                                                            ? mod.getNameGenerationService(server) : null;
                                                                    return net.minecraft.commands.SharedSuggestionProvider.suggest(
                                                                            svc != null ? svc.cultures().stream()
                                                                                    .map(com.storynpcs.domain.common.NamespacedId::asString)
                                                                                    .toList() : java.util.List.of(),
                                                                            builder);
                                                                })
                                                                .executes(StoryNpcsCommands::randomizeNpcName)))
                                                .then(Commands.argument("value", StringArgumentType.greedyString())
                                                        .executes(StoryNpcsCommands::setNpcName))))
                                .then(Commands.literal("title")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .then(Commands.argument("value", StringArgumentType.greedyString())
                                                        .executes(StoryNpcsCommands::setNpcTitle))))
                                .then(Commands.literal("skin")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .then(Commands.argument("texture", StringArgumentType.greedyString())
                                                        .suggests((ctx, builder) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                                                                mod(ctx).getSkinSync().store().ids().stream().map(NamespacedId::toString), builder))
                                                        .executes(StoryNpcsCommands::setNpcSkin))))
                                .then(Commands.literal("health")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .then(Commands.argument("value", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(1.0, 100000.0))
                                                        .executes(StoryNpcsCommands::setNpcHealth))))
                                .then(Commands.literal("damage")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .then(Commands.argument("value", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0.0, 10000.0))
                                                        .executes(StoryNpcsCommands::setNpcDamage))))
                                .then(Commands.literal("speed")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .then(Commands.argument("value", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0.01, 5.0))
                                                        .executes(StoryNpcsCommands::setNpcSpeed))))
                                .then(Commands.literal("range")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .then(Commands.argument("value", IntegerArgumentType.integer(0, 256))
                                                        .executes(StoryNpcsCommands::setNpcRange))))
                                .then(Commands.literal("movement")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .then(Commands.argument("type", StringArgumentType.word())
                                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("standing", "wandering", "pathing"), b))
                                                        .executes(StoryNpcsCommands::setNpcMovement))))
                                .then(Commands.literal("stance")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .then(Commands.argument("type", StringArgumentType.word())
                                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("guard", "passive", "neutral", "aggressive", "evasive"), b))
                                                        .executes(StoryNpcsCommands::setNpcStance))))
                                // P9-3 mark/visibility parity on the definition surface
                                .then(Commands.literal("marks")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .then(Commands.literal("clear")
                                                        .executes(ctx -> setNpcMarks(ctx, null, null)))
                                                .then(Commands.argument("color", StringArgumentType.word())
                                                        .executes(ctx -> setNpcMarks(ctx,
                                                                StringArgumentType.getString(ctx, "color"), null))
                                                        .then(Commands.argument("quest_id", ResourceLocationArgument.id())
                                                                .suggests(QUEST_IDS)
                                                                .executes(ctx -> setNpcMarks(ctx,
                                                                        StringArgumentType.getString(ctx, "color"),
                                                                        getNamespacedId(ctx, "quest_id")))))))
                                .then(Commands.literal("visibility")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .then(Commands.argument("mode", IntegerArgumentType.integer(0, 2))
                                                        .executes(StoryNpcsCommands::setNpcVisibility))))
                                .then(Commands.literal("dialogue")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .then(Commands.argument("dialogue_id", ResourceLocationArgument.id())
                                                        .suggests(DIALOGUE_IDS)
                                                        .executes(StoryNpcsCommands::setNpcDialogue))))
                                .then(Commands.literal("variant")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .then(Commands.argument("type", StringArgumentType.word())
                                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                                List.of("humanoid", "alex", "classic_64x32",
                                                                        "golem", "flying", "dragon", "slime",
                                                                        "crystal", "pony"), b))
                                                        .executes(StoryNpcsCommands::setNpcVariant))))
                                .then(Commands.literal("mob")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .then(Commands.literal("human")
                                                        .executes(ctx -> setNpcMob(ctx, "")))
                                                .then(Commands.argument("mob", ResourceLocationArgument.id())
                                                        .suggests((c, b) -> SharedSuggestionProvider.suggestResource(
                                                                net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
                                                                        .stream().filter(com.storynpcs.entity.MobBody::canBe)
                                                                        .map(net.minecraft.world.entity.EntityType::getKey), b))
                                                        .executes(ctx -> setNpcMob(ctx, ResourceLocationArgument
                                                                .getId(ctx, "mob").toString())))))
                                .then(Commands.literal("part")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .then(Commands.argument("part", StringArgumentType.word())
                                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                                List.of("beard", "ears", "horns", "snout",
                                                                        "tail", "wings", "fin", "skirt",
                                                                        "eyes", "clear"), b))
                                                        .then(Commands.argument("type", IntegerArgumentType.integer(0, 9))
                                                                .then(Commands.argument("color", StringArgumentType.word())
                                                                        .then(Commands.argument("behavior", StringArgumentType.word())
                                                                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                                                        List.of("none", "follow_head", "animated"), b))
                                                                                .executes(StoryNpcsCommands::setNpcPart))))
                                                        .executes(StoryNpcsCommands::clearNpcPart))))
                                .then(Commands.literal("faction")
                                        .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                                .suggests(NPC_IDS)
                                                .then(Commands.argument("faction_id", ResourceLocationArgument.id())
                                                        .suggests(FACTION_IDS)
                                                        .executes(StoryNpcsCommands::setNpcFaction)))))
                        .then(Commands.literal("emote")
                                .requires(Right.NPCS::has)
                                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                        .suggests(NPC_IDS)
                                        .then(Commands.argument("type", StringArgumentType.word())
                                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                        List.of("none", "aim", "bow", "crawl", "dance",
                                                                "hug", "no", "point", "wave", "yes"), b))
                                                .executes(StoryNpcsCommands::playNpcEmote)
                                                .then(Commands.argument("duration", IntegerArgumentType.integer(1, 1200))
                                                        .executes(StoryNpcsCommands::playNpcEmote)))))
                        .then(Commands.literal("delete")
                                .requires(Right.NPCS::has)
                                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                        .suggests(NPC_IDS)
                                        .executes(StoryNpcsCommands::deleteNpc)))
                        .then(npcRuleCommands())
                        .then(npcAbilityCommands())
                        .then(npcTradeCommands())
                        .then(npcBankCommands()))
                // Dialogue commands
                .then(Commands.literal("dialogue")
                        .requires(orHelper(Right.DIALOGUES))
                        .executes(StoryNpcsCommands::sendDialogueHelp)
                        .then(Commands.literal("list").executes(StoryNpcsCommands::listDialogues))
                        .then(Commands.literal("info")
                                .then(Commands.argument("dialogue_id", ResourceLocationArgument.id())
                                        .suggests(DIALOGUE_IDS)
                                        .executes(StoryNpcsCommands::infoDialogue)))
                        .then(Commands.literal("create")
                                .requires(Right.DIALOGUES::has)
                                .then(Commands.argument("dialogue_id", ResourceLocationArgument.id())
                                        .executes(ctx -> createDialogue(ctx, null))
                                        .then(Commands.argument("title", StringArgumentType.greedyString())
                                                .executes(ctx -> createDialogue(ctx, StringArgumentType.getString(ctx, "title"))))))
                        .then(Commands.literal("edit")
                                .requires(Right.DIALOGUES::has)
                                .then(Commands.argument("dialogue_id", ResourceLocationArgument.id())
                                        .suggests(DIALOGUE_IDS)
                                        .executes(StoryNpcsCommands::editDialogue)))
                        .then(Commands.literal("delete")
                                .requires(Right.DIALOGUES::has)
                                .then(Commands.argument("dialogue_id", ResourceLocationArgument.id())
                                        .suggests(DIALOGUE_IDS)
                                        .executes(StoryNpcsCommands::deleteDialogue)))
                        .then(Commands.literal("start")
                                .requires(Right.PLAYERS::has)
                                .then(Commands.argument("dialogue_id", ResourceLocationArgument.id())
                                        .suggests(DIALOGUE_IDS)
                                        .executes(ctx -> startDialogue(ctx, null))
                                        .then(Commands.argument("player", EntityArgument.player())
                                                .executes(ctx -> startDialogue(ctx, EntityArgument.getPlayer(ctx, "player"))))))
                        // P9-3 dialog read-marker parity (target /noppes dialog read|unread)
                        .then(Commands.literal("markread")
                                .requires(Right.PLAYERS::has)
                                .then(Commands.argument("dialogue_id", ResourceLocationArgument.id())
                                        .suggests(DIALOGUE_IDS)
                                        .then(Commands.argument("player", EntityArgument.player())
                                                .executes(ctx -> dialogueMarkRead(ctx, true)))))
                        .then(Commands.literal("unmarkread")
                                .requires(Right.PLAYERS::has)
                                .then(Commands.argument("dialogue_id", ResourceLocationArgument.id())
                                        .suggests(DIALOGUE_IDS)
                                        .then(Commands.argument("player", EntityArgument.player())
                                                .executes(ctx -> dialogueMarkRead(ctx, false))))))
                // Quest commands
                .then(questCommands())
                // Faction commands
                .then(factionCommands())
                .then(mailCommands())
                .then(schemaCommands())
                .then(com.storynpcs.zone.ZoneCommands.build())
                .then(panelCommands())
                // P10-1: the unified authoring hub — a navigation shell routing
                // to every parity-domain panel/editor.
                .then(Commands.literal("hub").requires(Right::hasAny)
                        .executes(StoryNpcsCommands::openHub))
                .then(BlockListCommand.create())
                // Follower commands (permission 0: available to players commanding their own hired followers)
                .then(Commands.literal("follower")
                        .executes(StoryNpcsCommands::sendFollowerHelp)
                        .then(Commands.literal("recall")
                                .executes(StoryNpcsCommands::recallFollowers))
                        .then(Commands.literal("formation")
                                .then(Commands.argument("formation", StringArgumentType.word())
                                        .executes(ctx -> setFollowerFormationCmd(ctx, -1, 2.5))
                                        .then(Commands.argument("slot", IntegerArgumentType.integer(-1, 64))
                                                .executes(ctx -> setFollowerFormationCmd(ctx, IntegerArgumentType.getInteger(ctx, "slot"), 2.5))
                                                .then(Commands.argument("spacing", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0.5, 16.0))
                                                        .executes(ctx -> setFollowerFormationCmd(ctx,
                                                                IntegerArgumentType.getInteger(ctx, "slot"),
                                                                com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "spacing")))))))
                        .then(Commands.literal("state")
                                .then(Commands.argument("state", StringArgumentType.word())
                                        .executes(StoryNpcsCommands::setFollowerStateCmd)))
                        // P9-3 owner parity: report / reassign loaded follower owners
                        .then(Commands.literal("owner")
                                .executes(StoryNpcsCommands::followerOwnerReport)
                                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                                        .suggests(NPC_IDS)
                                        .executes(ctx -> followerOwnerReport(ctx))
                                        .then(Commands.argument("player", EntityArgument.player())
                                                .executes(ctx -> followerOwnerSet(ctx,
                                                        EntityArgument.getPlayer(ctx, "player")))))));

        dispatcher.register(root);
        // Register alias /sn (inherits subcommand permissions from root and executes help when called alone)
        dispatcher.register(Commands.literal("sn").executes(StoryNpcsCommands::sendHelp).redirect(dispatcher.getRoot().getChild("storynpcs")));
    }

    /**
     * The `schema` subtree (issue #149, parity for `/noppes schema`): list
     * available schematics, start a bounded build, stop, and report progress.
     * Builds run through {@link com.storynpcs.service.SchematicBuildService}
     * at a per-tick budget — the command never places blocks synchronously.
     */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> schemaCommands() {
        return Commands.literal("schema")
                .requires(Right.BUILD::has)
                .then(Commands.literal("list").executes(StoryNpcsCommands::schemaList))
                .then(Commands.literal("info").executes(StoryNpcsCommands::schemaInfo))
                .then(Commands.literal("stop").executes(StoryNpcsCommands::schemaStop))
                .then(Commands.literal("build")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .then(Commands.argument("pos", Vec3Argument.vec3())
                                        .executes(ctx -> schemaBuild(ctx, 0))
                                        .then(Commands.argument("rotation",
                                                        IntegerArgumentType.integer(0, 3))
                                                .executes(ctx -> schemaBuild(ctx,
                                                        IntegerArgumentType.getInteger(ctx, "rotation")))))));
    }

    private static int schemaList(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        var names = com.storynpcs.domain.schematic.SchematicStore.list(source.getServer());
        if (names.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("command.storynpcs.no_schematics_available_bundled_assets_should"), false);
            return 1;
        }
        source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.schematic_s", names.size(), String.join(", ", names)), false);
        return names.size();
    }

    private static int schemaInfo(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        StoryNpcs mod = modOrNull(ctx);
        var status = mod != null ? mod.getSchematicBuildService().status()
                : java.util.List.<com.storynpcs.service.SchematicBuildService.BuildStatus>of();
        var results = mod != null ? mod.getSchematicBuildService().recentResults()
                : java.util.List.<com.storynpcs.service.SchematicBuildService.BuildResult>of();
        for (var s : status) {
            source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.in_placed_skipped_unloaded_unresolved",
                    s.name(), s.dimension(), s.placed(), s.total(), s.skippedUnloaded(), s.unresolved()), false);
        }
        for (var r : results) {
            source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.done_in_placed_skipped_unloaded_unresolved",
                    r.name(), r.dimension(), r.placed(), r.total(), r.skippedUnloaded(), r.unresolved(), r.blockEntitiesApplied(), r.blockEntitiesSkipped()), false);
        }
        if (status.isEmpty() && results.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("command.storynpcs.no_active_or_recent_schematic_builds"), false);
            return 1;
        }
        return status.size() + results.size();
    }

    private static int schemaStop(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        StoryNpcs mod = modOrNull(ctx);
        int stopped = mod != null ? mod.getSchematicBuildService().stop(source.getLevel()) : 0;
        int finalStopped = stopped;
        source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.stopped_active_build_s_in_this", finalStopped), true);
        return stopped;
    }

    private static int schemaBuild(CommandContext<CommandSourceStack> ctx, int quarterTurns) {
        CommandSourceStack source = ctx.getSource();
        StoryNpcs mod = modOrNull(ctx);
        if (mod == null) {
            source.sendFailure(Component.translatable("command.storynpcs.mod_services_unavailable"));
            return 0;
        }
        String name = StringArgumentType.getString(ctx, "name");
        var result = com.storynpcs.domain.schematic.SchematicStore.load(source.getServer(), name);
        if (result.schematic().isEmpty()) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.text", result.error()));
            return 0;
        }
        var schematic = result.schematic().get();
        var origin = net.minecraft.core.BlockPos.containing(Vec3Argument.getVec3(ctx, "pos"));
        var rejection = mod.getSchematicBuildService().startBuild(
                source.getLevel(), schematic, origin, quarterTurns);
        if (rejection.isPresent()) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.text", rejection.get()));
            return 0;
        }
        for (String diagnostic : schematic.diagnostics()) {
            source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.text_2", diagnostic), false);
        }
        source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.building_xx_at_budgeted_per_tick",
                    schematic.name(), schematic.width(), schematic.height(), schematic.length(), origin.toShortString()), true);
        return 1;
    }

    /**
     * The `panel` subtree (issue #150 — player-facing screens): opens the
     * server-issued panel views for quest log, factions, mail, and transport.
     * Permission 0 — a player only ever sees their own progression data, and
     * every panel commit is re-authorized by the server session.
     */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> panelCommands() {
        return Commands.literal("panel")
                .then(Commands.literal("quests")
                        .executes(ctx -> openPanel(ctx, com.storynpcs.service.PlayerPanelViews.PANEL_QUEST_LOG)))
                .then(Commands.literal("factions")
                        .executes(ctx -> openPanel(ctx, com.storynpcs.service.PlayerPanelViews.PANEL_FACTIONS)))
                .then(Commands.literal("mail")
                        .executes(ctx -> openPanel(ctx, com.storynpcs.service.PlayerPanelViews.PANEL_MAIL)))
                .then(Commands.literal("transport")
                        .executes(ctx -> openPanel(ctx, com.storynpcs.service.PlayerPanelViews.PANEL_TRANSPORT)))
                .then(Commands.literal("party")
                        .executes(ctx -> openPanel(ctx, com.storynpcs.service.PlayerPanelViews.PANEL_PARTY)))
                .then(Commands.literal("companions")
                        .executes(ctx -> openPanel(ctx, com.storynpcs.service.PlayerPanelViews.PANEL_COMPANIONS)))
                .then(Commands.literal("hire")
                        .executes(ctx -> openPanel(ctx, com.storynpcs.service.PlayerPanelViews.PANEL_FOLLOWER_HIRE)))
                .then(Commands.literal("achievements")
                        .executes(ctx -> openPanel(ctx, com.storynpcs.service.PlayerPanelViews.PANEL_ACHIEVEMENTS)))
                .then(Commands.literal("carpentry")
                        .executes(ctx -> openPanel(ctx, com.storynpcs.service.PlayerPanelViews.PANEL_CARPENTRY)));
    }

    private static int openHub(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        if (!(source.getEntity() instanceof net.minecraft.server.level.ServerPlayer player)) {
            source.sendFailure(Component.translatable("command.storynpcs.the_hub_opens_for_players_only"));
            return 0;
        }
        var hub = com.storynpcs.network.ClientboundHubOpenPayload.of(player);
        if (hub.sections().isEmpty()) {
            source.sendFailure(PlayerText.of("gui.storynpcs.world.error.permission", Right.ADMIN.nodeName()));
            return 0;
        }
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, hub);
        return 1;
    }

    private static int openPanel(CommandContext<CommandSourceStack> ctx, String panel) {
        CommandSourceStack source = ctx.getSource();
        if (!(source.getEntity() instanceof net.minecraft.server.level.ServerPlayer player)) {
            source.sendFailure(Component.translatable("command.storynpcs.panels_open_for_players_only"));
            return 0;
        }
        com.storynpcs.network.StoryNpcsNetwork.sendPlayerPanel(player, panel);
        return 1;
    }

    /**
     * The `quest` subtree, built imperatively — the nested-brace registration style
     * used above is too error-prone at this depth (an earlier draft mis-attached
     * argument nodes). Reads, lifecycle, and authoring subcommands in one place.
     */
    /**
     * Free-form quest target argument. Unlike {@link StringArgumentType#word()},
     * accepts ':' so unquoted ids like {@code minecraft:zombie} parse as one token;
     * quoted strings allow spaces for location descriptions like {@code "market square"}.
     */
    public static final class TargetArgument implements ArgumentType<String> {
        private static final TargetArgument INSTANCE = new TargetArgument();

        public static TargetArgument target() {
            return INSTANCE;
        }

        @Override
        public String parse(StringReader reader) throws CommandSyntaxException {
            if (reader.canRead() && StringReader.isQuotedStringStart(reader.peek())) {
                char quote = reader.read();
                return reader.readStringUntil(quote);
            }
            int start = reader.getCursor();
            while (reader.canRead() && isTargetChar(reader.peek())) {
                reader.skip();
            }
            String value = reader.getString().substring(start, reader.getCursor());
            if (value.isEmpty()) {
                throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherParseException()
                        .createWithContext(reader, "Expected a target value");
            }
            return value;
        }

        private static boolean isTargetChar(char c) {
            return c >= '0' && c <= '9'
                    || c >= 'a' && c <= 'z'
                    || c >= 'A' && c <= 'Z'
                    || c == '_' || c == '-' || c == '.' || c == '+'
                    || c == ':' || c == '/' || c == ',' || c == '#' || c == '*' || c == '@';
        }

        @Override
        public java.util.Collection<String> getExamples() {
            return java.util.List.of("minecraft:zombie", "minecraft:diamond", "\"town square\"");
        }
    }

    /** Who helps players with their quests has to look things up. To other players the lists would tell the whole story. */
    private static java.util.function.Predicate<CommandSourceStack> orHelper(Right right) {
        return source -> right.has(source) || Right.PLAYERS.has(source);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> questCommands() {
        var quest = Commands.literal("quest")
                .requires(orHelper(Right.QUESTS))
                .executes(StoryNpcsCommands::sendQuestHelp)
                .then(Commands.literal("list").executes(StoryNpcsCommands::listQuests))
                .then(Commands.literal("info")
                        .then(Commands.argument("quest_id", ResourceLocationArgument.id())
                                .suggests(QUEST_IDS)
                                .executes(StoryNpcsCommands::infoQuest)));

        var questIdStart = Commands.argument("quest_id", ResourceLocationArgument.id())
                .suggests(QUEST_IDS)
                .executes(ctx -> startQuest(ctx, null))
                .then(Commands.argument("player", EntityArgument.player())
                        .executes(ctx -> startQuest(ctx, EntityArgument.getPlayer(ctx, "player"))));
        quest.then(Commands.literal("start").requires(Right.PLAYERS::has).then(questIdStart));

        var questIdComplete = Commands.argument("quest_id", ResourceLocationArgument.id())
                .suggests(QUEST_IDS)
                .executes(ctx -> completeQuest(ctx, null))
                .then(Commands.argument("player", EntityArgument.player())
                        .executes(ctx -> completeQuest(ctx, EntityArgument.getPlayer(ctx, "player"))));
        quest.then(Commands.literal("complete").requires(Right.PLAYERS::has).then(questIdComplete));

        // Explicit reset — reopens a completed RESET-type quest (issue #8 parity:
        // quests whose repeat policy requires an operator reset).
        var questIdReset = Commands.argument("quest_id", ResourceLocationArgument.id())
                .suggests(QUEST_IDS)
                .executes(ctx -> resetQuest(ctx, null))
                .then(Commands.argument("player", EntityArgument.player())
                        .executes(ctx -> resetQuest(ctx, EntityArgument.getPlayer(ctx, "player"))));
        quest.then(Commands.literal("reset").requires(Right.PLAYERS::has).then(questIdReset));

        // P9-3: objective report + direct progress add (target /noppes quest)
        var questIdObjectives = Commands.argument("quest_id", ResourceLocationArgument.id())
                .suggests(QUEST_IDS)
                .executes(ctx -> reportQuestObjectives(ctx, null))
                .then(Commands.argument("player", EntityArgument.player())
                        .executes(ctx -> reportQuestObjectives(ctx, EntityArgument.getPlayer(ctx, "player"))));
        quest.then(Commands.literal("objectives").requires(Right.PLAYERS::has).then(questIdObjectives));

        var questIdProgress = Commands.argument("quest_id", ResourceLocationArgument.id())
                .suggests(QUEST_IDS)
                .then(Commands.argument("objective_id", StringArgumentType.word())
                        .then(Commands.argument("amount", IntegerArgumentType.integer(0))
                                .executes(ctx -> setQuestProgress(ctx, null))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(ctx -> setQuestProgress(ctx, EntityArgument.getPlayer(ctx, "player"))))));
        quest.then(Commands.literal("progress").requires(Right.PLAYERS::has).then(questIdProgress));

        // Authoring — create / set / objective / reward (issue #17)
        var questIdCreate = Commands.argument("quest_id", ResourceLocationArgument.id())
                .executes(ctx -> createQuest(ctx, null))
                .then(Commands.argument("title", StringArgumentType.greedyString())
                        .executes(ctx -> createQuest(ctx, StringArgumentType.getString(ctx, "title"))));
        quest.then(Commands.literal("create").requires(Right.QUESTS::has).then(questIdCreate));

        var questIdSet = Commands.argument("quest_id", ResourceLocationArgument.id()).suggests(QUEST_IDS);
        questIdSet.then(Commands.literal("description")
                .then(Commands.argument("value", StringArgumentType.greedyString())
                        .executes(ctx -> setQuestField(ctx, "description"))));
        questIdSet.then(Commands.literal("category")
                .then(Commands.argument("value", StringArgumentType.word())
                        .executes(ctx -> setQuestField(ctx, "category"))));
        questIdSet.then(Commands.literal("repeatType")
                .then(Commands.argument("value", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                List.of("ONCE", "NORMAL", "REPEATABLE", "DAILY", "WEEKLY", "RESET", "INSTANT"), b))
                        .executes(ctx -> setQuestField(ctx, "repeatType"))));
        questIdSet.then(Commands.literal("timeLimit")
                .then(Commands.argument("value", StringArgumentType.greedyString())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("0", "1:30", "5:00", "1:00:00"), b))
                        .executes(ctx -> setQuestField(ctx, "timeLimit"))));
        quest.then(Commands.literal("set").requires(Right.QUESTS::has).then(questIdSet));

        var objectiveAdd = Commands.literal("add")
                .then(Commands.argument("quest_id", ResourceLocationArgument.id())
                        .suggests(QUEST_IDS)
                        .then(IntegrationCommands.kindOf(OutsideKind.Use.STEP, "requiredCount", (ctx, kind, target, count) ->
                                addQuestObjective(ctx, QuestObjective.Type.CUSTOM, kind.id(), target, count)))
                        .then(Commands.literal("ESCORT_NPC").then(Commands.argument("target", ResourceLocationArgument.id())
                                .suggests(NPC_IDS)
                                .then(Commands.argument("destination", StringArgumentType.greedyString())
                                        .executes(StoryNpcsCommands::addEscort))))
                        .then(Commands.argument("type", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                        List.of("KILL_ENTITY", "COLLECT_ITEM", "VISIT_LOCATION", "TALK_TO_NPC", "CRAFT_ITEM",
                                                "FISH_ITEM", "USE_BLOCK", "DEFEND", "UPGRADE_ITEM", "FINISH_DUNGEON", "CUSTOM"), b))
                                .then(Commands.argument("target", TargetArgument.target())
                                        .then(Commands.argument("requiredCount", IntegerArgumentType.integer(1, 100000))
                                                .executes(StoryNpcsCommands::addQuestObjective)))));
        var objectiveRemove = Commands.literal("remove")
                .then(Commands.argument("quest_id", ResourceLocationArgument.id())
                        .suggests(QUEST_IDS)
                        .then(Commands.argument("objective_id", StringArgumentType.word())
                                .executes(StoryNpcsCommands::removeQuestObjective)));
        var objectiveSet = Commands.argument("objective_id", StringArgumentType.word());
        for (String field : List.of("destination", "enemies", "enemyCount", "ambushes")) {
            objectiveSet.then(Commands.literal(field).then(Commands.argument("value", StringArgumentType.greedyString())
                    .executes(ctx -> setQuestObjective(ctx, field))));
        }
        quest.then(Commands.literal("objective").requires(Right.QUESTS::has)
                .then(objectiveAdd).then(objectiveRemove)
                .then(Commands.literal("set").then(Commands.argument("quest_id", ResourceLocationArgument.id())
                        .suggests(QUEST_IDS).then(objectiveSet))));

        var rewardAdd = Commands.literal("add")
                .then(Commands.argument("quest_id", ResourceLocationArgument.id())
                        .suggests(QUEST_IDS)
                        .then(IntegrationCommands.kindOf(OutsideKind.Use.REWARD, "amount", (ctx, kind, target, amount) ->
                                addQuestReward(ctx, QuestReward.Type.CUSTOM, kind.id(), target, amount)))
                        .then(Commands.argument("type", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                        List.of("EXPERIENCE", "ITEM", "FACTION_POINTS", "COMMAND", "TITLE"), b))
                                .then(Commands.argument("target", TargetArgument.target())
                                        .then(Commands.argument("amount", IntegerArgumentType.integer(1, 100000))
                                                .executes(StoryNpcsCommands::addQuestReward)))));
        var rewardRemove = Commands.literal("remove")
                .then(Commands.argument("quest_id", ResourceLocationArgument.id())
                        .suggests(QUEST_IDS)
                        .then(Commands.argument("index", IntegerArgumentType.integer(1))
                                .executes(StoryNpcsCommands::removeQuestReward)));
        quest.then(Commands.literal("reward").requires(Right.QUESTS::has)
                .then(rewardAdd).then(rewardRemove));

        // GUI entry point — /storynpcs quest gui [quest_id]
        var questIdGui = Commands.argument("quest_id", ResourceLocationArgument.id())
                .suggests(QUEST_IDS)
                .executes(ctx -> openQuestGui(ctx, getNamespacedId(ctx, "quest_id")));
        quest.then(Commands.literal("gui").requires(Right.QUESTS::has)
                .executes(ctx -> openQuestGui(ctx, null))
                .then(questIdGui));

        quest.then(Commands.literal("delete").requires(Right.QUESTS::has)
                .then(Commands.argument("quest_id", ResourceLocationArgument.id())
                        .suggests(QUEST_IDS)
                        .executes(StoryNpcsCommands::deleteQuest)));

        return quest;
    }

    /**
     * Player-facing mailbox commands (issue #71 — postman/mailbox role foundation).
     * 1-based indices, matching this repo's other list-then-index UI conventions
     * (e.g. NpcRulesScreen's row numbering).
     */
    private static LiteralArgumentBuilder<CommandSourceStack> mailCommands() {
        return Commands.literal("mail")
                .executes(ctx -> listMail(ctx, null))
                .then(Commands.literal("list")
                        .executes(ctx -> listMail(ctx, null))
                        .then(Commands.argument("player", EntityArgument.player())
                                .requires(Right.PLAYERS::has)
                                .executes(ctx -> listMail(ctx, EntityArgument.getPlayer(ctx, "player")))))
                .then(Commands.literal("collect").executes(StoryNpcsCommands::collectMail))
                .then(Commands.literal("read")
                        .then(Commands.argument("index", IntegerArgumentType.integer(1))
                                .executes(ctx -> readMail(ctx, IntegerArgumentType.getInteger(ctx, "index")))))
                .then(Commands.literal("delete")
                        .then(Commands.argument("index", IntegerArgumentType.integer(1))
                                .executes(ctx -> deleteMail(ctx, IntegerArgumentType.getInteger(ctx, "index")))));
    }

    private static int listMail(CommandContext<CommandSourceStack> ctx, ServerPlayer targetPlayer) {
        ServerPlayer player = targetPlayer;
        if (player == null) {
            if (ctx.getSource().getEntity() instanceof ServerPlayer sp) {
                player = sp;
            } else {
                ctx.getSource().sendFailure(Component.translatable("command.storynpcs.player_must_be_specified_when_executed"));
                return 0;
            }
        }
        var service = mod(ctx).getApplicationService();
        var mail = service.getMailbox(player.getUUID());
        int waiting = service.countQuestMail(player.getUUID());
        if (waiting > 0) {
            ctx.getSource().sendSuccess(() -> com.storynpcs.runtime.quest.KeptItems.waiting(waiting), false);
        }
        if (mail.isEmpty()) {
            if (waiting == 0) {
                ctx.getSource().sendSuccess(() -> Component.translatable("command.storynpcs.mailbox_is_empty"), false);
            }
            return 1;
        }
        for (int i = 0; i < mail.size(); i++) {
            var m = mail.get(i);
            int idx = i + 1;
            String prefix = m.isRead() ? "§7" : "§f§l";
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.from",
                    prefix, idx, (m.isRead() ? "" : "§e(new) "), m.getSender(), m.getSubject()), false);
        }
        return mail.size();
    }

    /** Hands over items that did not fit into the inventory, so nobody needs a postman for them. */
    private static int collectMail(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        if (!com.storynpcs.runtime.quest.KeptItems.handOver(player, mod(ctx).getApplicationService())) {
            ctx.getSource().sendFailure(com.storynpcs.runtime.PlayerText.of("command.storynpcs.mail.nothing_waiting"));
            return 0;
        }
        return 1;
    }

    private static int readMail(CommandContext<CommandSourceStack> ctx, int index1Based) {
        if (!(ctx.getSource().getEntity() instanceof ServerPlayer player)) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.only_a_player_can_read_their"));
            return 0;
        }
        var service = mod(ctx).getApplicationService();
        var mail = service.getMailbox(player.getUUID());
        if (index1Based < 1 || index1Based > mail.size()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.mail_index_out_of_range_1", index1Based, mail.size()));
            return 0;
        }
        var message = mail.get(index1Based - 1);
        var readResult = service.markMailRead(new com.storynpcs.service.PlayerProgressionActionRequest(
                "mail.read", "command", player.getUUID(), player.getUUID(),
                java.util.UUID.randomUUID(), Right.PLAYERS.has(ctx.getSource()) ? 2 : -1),
                message.getId());
        if (!readResult.applied() && !readResult.decision().allowed()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.text_3",
                    readResult.decision().code(), readResult.decision().message()));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.from_2",
                    message.getSender(), message.getSubject(), message.getBody()), false);
        return 1;
    }

    private static int deleteMail(CommandContext<CommandSourceStack> ctx, int index1Based) {
        if (!(ctx.getSource().getEntity() instanceof ServerPlayer player)) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.only_a_player_can_delete_their"));
            return 0;
        }
        var service = mod(ctx).getApplicationService();
        var mail = service.getMailbox(player.getUUID());
        if (index1Based < 1 || index1Based > mail.size()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.mail_index_out_of_range_1", index1Based, mail.size()));
            return 0;
        }
        var message = mail.get(index1Based - 1);
        var deleteResult = service.deleteMail(new com.storynpcs.service.PlayerProgressionActionRequest(
                "mail.delete", "command", player.getUUID(), player.getUUID(),
                java.util.UUID.randomUUID(), Right.PLAYERS.has(ctx.getSource()) ? 2 : -1),
                message.getId());
        if (!deleteResult.applied() && !deleteResult.decision().allowed()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.text_3",
                    deleteResult.decision().code(), deleteResult.decision().message()));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.deleted_mail", message.getSubject()), false);
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> factionCommands() {
        var faction = Commands.literal("faction")
                .requires(orHelper(Right.FACTIONS))
                .executes(StoryNpcsCommands::sendFactionHelp)
                .then(Commands.literal("list").executes(StoryNpcsCommands::listFactions))
                .then(Commands.literal("info")
                        .then(Commands.argument("faction_id", ResourceLocationArgument.id())
                                .suggests(FACTION_IDS)
                                .executes(StoryNpcsCommands::infoFaction)));

        var factionIdSet = Commands.argument("faction_id", ResourceLocationArgument.id())
                .suggests(FACTION_IDS)
                .then(Commands.argument("points", IntegerArgumentType.integer())
                        .executes(ctx -> setFaction(ctx, null))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> setFaction(ctx, EntityArgument.getPlayer(ctx, "player")))));
        faction.then(Commands.literal("set").requires(Right.PLAYERS::has).then(factionIdSet));

        var factionIdAdjust = Commands.argument("faction_id", ResourceLocationArgument.id())
                .suggests(FACTION_IDS)
                .then(Commands.argument("delta", IntegerArgumentType.integer())
                        .executes(ctx -> adjustFaction(ctx, null))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> adjustFaction(ctx, EntityArgument.getPlayer(ctx, "player")))));
        faction.then(Commands.literal("adjust").requires(Right.PLAYERS::has).then(factionIdAdjust));

        // P9-3: reset standing to the faction's authored default; remove the entry
        var factionIdReset = Commands.argument("faction_id", ResourceLocationArgument.id())
                .suggests(FACTION_IDS)
                .executes(ctx -> resetFaction(ctx, null))
                .then(Commands.argument("player", EntityArgument.player())
                        .executes(ctx -> resetFaction(ctx, EntityArgument.getPlayer(ctx, "player"))));
        faction.then(Commands.literal("reset").requires(Right.PLAYERS::has).then(factionIdReset));

        var factionIdRemove = Commands.argument("faction_id", ResourceLocationArgument.id())
                .suggests(FACTION_IDS)
                .executes(ctx -> removeFaction(ctx, null))
                .then(Commands.argument("player", EntityArgument.player())
                        .executes(ctx -> removeFaction(ctx, EntityArgument.getPlayer(ctx, "player"))));
        faction.then(Commands.literal("remove").requires(Right.PLAYERS::has).then(factionIdRemove));

        // Authoring — create / configure (issue #18)
        var factionIdCreate = Commands.argument("faction_id", ResourceLocationArgument.id())
                .executes(ctx -> createFaction(ctx, null))
                .then(Commands.argument("name", StringArgumentType.greedyString())
                        .executes(ctx -> createFaction(ctx, StringArgumentType.getString(ctx, "name"))));
        faction.then(Commands.literal("create").requires(Right.FACTIONS::has).then(factionIdCreate));

        var factionIdConfigure = Commands.argument("faction_id", ResourceLocationArgument.id())
                .suggests(FACTION_IDS);
        factionIdConfigure.then(Commands.literal("defaultPoints")
                .then(Commands.argument("value", IntegerArgumentType.integer())
                        .executes(ctx -> configureFaction(ctx, "defaultPoints"))));
        factionIdConfigure.then(Commands.literal("hostileThreshold")
                .then(Commands.argument("value", IntegerArgumentType.integer())
                        .executes(ctx -> configureFaction(ctx, "hostileThreshold"))));
        factionIdConfigure.then(Commands.literal("friendlyThreshold")
                .then(Commands.argument("value", IntegerArgumentType.integer())
                        .executes(ctx -> configureFaction(ctx, "friendlyThreshold"))));
        faction.then(Commands.literal("configure").requires(Right.FACTIONS::has).then(factionIdConfigure));

        // GUI entry point — /storynpcs faction gui [faction_id]
        var factionIdGui = Commands.argument("faction_id", ResourceLocationArgument.id())
                .suggests(FACTION_IDS)
                .executes(ctx -> openFactionGui(ctx, getNamespacedId(ctx, "faction_id")));
        faction.then(Commands.literal("gui").requires(Right.FACTIONS::has)
                .executes(ctx -> openFactionGui(ctx, null))
                .then(factionIdGui));

        faction.then(Commands.literal("delete").requires(Right.FACTIONS::has)
                .then(Commands.argument("faction_id", ResourceLocationArgument.id())
                        .suggests(FACTION_IDS)
                        .executes(StoryNpcsCommands::deleteFaction)
                        .then(Commands.argument("fallback_id", ResourceLocationArgument.id())
                                .suggests(FACTION_IDS)
                                .executes(StoryNpcsCommands::deleteFaction))));

        return faction;
    }

    /**
     * /storynpcs npc rule — behavior rule authoring (issue #19).
     * Grammar: rule list|remove|add on an NPC. `add` takes a trigger word then a
     * condition literal subtree then an action literal subtree, e.g.
     *   npc rule add storynpcs:guard on_damaged health_percent le 0.5 yield_combat
     * Condition literals: always, actor_is_player, faction_standing &lt;faction&gt;
     * &lt;standing&gt;, health_percent le|gt &lt;0..1&gt;, strike_count le|gt &lt;n&gt;.
     * Action literals: send_message &lt;text&gt;, add_threat [amount],
     * shout_alert &lt;radius&gt; &lt;msg&gt;, yield_combat [fraction] [dialogue],
     * change_stance &lt;stance&gt;, adjust_faction &lt;faction&gt; &lt;delta&gt;.
     * COMPOSITE conditions are intentionally not exposed — they need nested
     * sub-conditions that don't fit a flat command grammar (documented scope cut).
     */
    private static LiteralArgumentBuilder<CommandSourceStack> npcRuleCommands() {
        var rule = Commands.literal("rule");

        // rule list <npc_id>
        rule.then(Commands.literal("list")
                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                        .suggests(NPC_IDS)
                        .executes(StoryNpcsCommands::listNpcRules)));

        // rule remove <npc_id> <index>  (1-based, matching npc rule list output)
        rule.then(Commands.literal("remove")
                .requires(Right.NPCS::has)
                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                        .suggests(NPC_IDS)
                        .then(Commands.argument("index", IntegerArgumentType.integer(1))
                                .executes(StoryNpcsCommands::removeNpcRule))));

        // rule add <npc_id> <trigger> <condition...> <action...>
        var triggerArg = Commands.argument("trigger", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                        List.of("on_damaged", "on_witness_assault", "on_interact",
                                "on_health_percent_drop", "on_target_lost", "on_tick", "on_yield"), b));

        // Conditions without arguments attach the action subtree directly.
        var always = Commands.literal("always");
        attachRuleActions(always, "always", null);
        triggerArg.then(always);

        var actorIsPlayer = Commands.literal("actor_is_player");
        attachRuleActions(actorIsPlayer, "actor_is_player", null);
        triggerArg.then(actorIsPlayer);

        var cStanding = Commands.argument("c_standing", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                        List.of("hostile", "neutral", "friendly"), b));
        attachRuleActions(cStanding, "faction_standing", null);
        triggerArg.then(Commands.literal("faction_standing")
                .then(Commands.argument("c_faction", ResourceLocationArgument.id())
                        .suggests(FACTION_IDS)
                        .then(cStanding)));

        for (String op : List.of("le", "gt")) {
            var hpThreshold = Commands.argument("c_threshold",
                    com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0.0, 1.0));
            attachRuleActions(hpThreshold, "health_percent", op);
            triggerArg.then(Commands.literal("health_percent")
                    .then(Commands.literal(op).then(hpThreshold)));

            var scThreshold = Commands.argument("c_threshold", IntegerArgumentType.integer(0));
            attachRuleActions(scThreshold, "strike_count", op);
            triggerArg.then(Commands.literal("strike_count")
                    .then(Commands.literal(op).then(scThreshold)));
        }

        rule.then(Commands.literal("add")
                .requires(Right.NPCS::has)
                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                        .suggests(NPC_IDS)
                        .then(triggerArg)));

        return rule;
    }

    /**
     * /storynpcs npc ability — authored combat abilities (#147).
     *
     *   npc ability list <npc_id>
     *   npc ability add <npc_id> <type> [trigger] [cooldown_ticks] [chance]
     *   npc ability set <npc_id> <index> <param> <value>
     *   npc ability spell <npc_id> <spell> [level] [trigger] [cooldown_ticks] [chance]
     *   npc ability remove <npc_id> <index>
     *
     * Params: range, strength, damage_multiplier, duration_ticks, amplifier,
     * bonus_damage, level, below_health_percent, cooldown_ticks, chance: each validated per-type by NpcAbility.validate() on the
     * canonical write path.
     */
    private static LiteralArgumentBuilder<CommandSourceStack> npcAbilityCommands() {
        var ability = Commands.literal("ability");

        ability.then(Commands.literal("list")
                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                        .suggests(NPC_IDS)
                        .executes(StoryNpcsCommands::listNpcAbilities)));

        ability.then(Commands.literal("remove")
                .requires(Right.NPCS::has)
                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                        .suggests(NPC_IDS)
                        .then(Commands.argument("index", IntegerArgumentType.integer(1))
                                .executes(StoryNpcsCommands::removeNpcAbility))));

        // Both "add" and "spell" end in these; which of them it was shows in the arguments before.
        var chanceArg = Commands.argument("chance",
                        com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0.0, 1.0))
                .executes(StoryNpcsCommands::addNpcAbility);
        var cooldownArg = Commands.argument("cooldown_ticks", IntegerArgumentType.integer(0, 1200))
                .executes(StoryNpcsCommands::addNpcAbility)
                .then(chanceArg);
        var triggerArg = Commands.argument("trigger", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                        List.of("attack", "damaged", "update"), b))
                .executes(StoryNpcsCommands::addNpcAbility)
                .then(cooldownArg);
        var typeArg = Commands.argument("type", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                        java.util.Arrays.stream(com.storynpcs.domain.ability.AbilityType.values())
                                .filter(t -> t != com.storynpcs.domain.ability.AbilityType.SPELL)
                                .map(t -> t.name().toLowerCase()).toList(), b))
                .executes(StoryNpcsCommands::addNpcAbility)
                .then(triggerArg);
        ability.then(Commands.literal("add")
                .requires(Right.NPCS::has)
                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                        .suggests(NPC_IDS)
                        .then(typeArg)));

        ability.then(Commands.literal("spell")
                .requires(Right.NPCS::has)
                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                        .suggests(NPC_IDS)
                        .then(Commands.argument("spell", ResourceLocationArgument.id())
                                .suggests(IntegrationCommands.SPELLS)
                                .executes(StoryNpcsCommands::addNpcSpell)
                                .then(Commands.argument("level", IntegerArgumentType.integer(1,
                                                com.storynpcs.domain.ability.NpcAbility.MAX_SPELL_LEVEL))
                                        .executes(StoryNpcsCommands::addNpcSpell)
                                        .then(triggerArg)))));

        var valueArg = Commands.argument("value", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg())
                .executes(StoryNpcsCommands::setNpcAbilityParam);
        var paramArg = Commands.argument("param", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                        List.of("range", "strength", "damage_multiplier",
                                "duration_ticks", "amplifier", "bonus_damage", "level",
                                "below_health_percent", "cooldown_ticks", "chance"), b))
                .then(valueArg);
        ability.then(Commands.literal("set")
                .requires(Right.NPCS::has)
                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                        .suggests(NPC_IDS)
                        .then(Commands.argument("index", IntegerArgumentType.integer(1))
                                .then(paramArg))));

        return ability;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> npcTradeCommands() {
        var trade = Commands.literal("trade");

        // trade enable <npc_id> [market_name]
        var npcEnable = Commands.argument("npc_id", ResourceLocationArgument.id())
                .suggests(NPC_IDS)
                .executes(ctx -> enableTrader(ctx, null))
                .then(Commands.argument("market_name", StringArgumentType.greedyString())
                        .executes(ctx -> enableTrader(ctx, StringArgumentType.getString(ctx, "market_name"))));
        trade.then(Commands.literal("enable")
                .requires(Right.NPCS::has)
                .then(npcEnable));

        // trade disable <npc_id>
        trade.then(Commands.literal("disable")
                .requires(Right.NPCS::has)
                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                        .suggests(NPC_IDS)
                        .executes(StoryNpcsCommands::disableTrader)));

        // trade list <npc_id>
        trade.then(Commands.literal("list")
                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                        .suggests(NPC_IDS)
                        .executes(StoryNpcsCommands::listTrades)));

        // trade remove <npc_id> <index>  (1-based, matching npc trade list output)
        trade.then(Commands.literal("remove")
                .requires(Right.NPCS::has)
                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                        .suggests(NPC_IDS)
                        .then(Commands.argument("index", IntegerArgumentType.integer(1))
                                .executes(StoryNpcsCommands::removeTrade))));

        // trade add <npc_id> <offer_item> <offer_count> <price_item> <price_count> [max_uses]
        var priceCount = Commands.argument("price_count", IntegerArgumentType.integer(1))
                .executes(ctx -> addTrade(ctx, 0))
                .then(Commands.argument("max_uses", IntegerArgumentType.integer(0))
                        .executes(ctx -> addTrade(ctx, IntegerArgumentType.getInteger(ctx, "max_uses"))));
        trade.then(Commands.literal("add")
                .requires(Right.NPCS::has)
                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                        .suggests(NPC_IDS)
                        .then(Commands.argument("offer_item", ResourceLocationArgument.id())
                                .then(Commands.argument("offer_count", IntegerArgumentType.integer(1))
                                        .then(Commands.argument("price_item", ResourceLocationArgument.id())
                                                .then(priceCount))))));

        return trade;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> npcBankCommands() {
        var bank = Commands.literal("bank");

        // bank enable <npc_id> [bank_name]
        var npcEnable = Commands.argument("npc_id", ResourceLocationArgument.id())
                .suggests(NPC_IDS)
                .executes(ctx -> enableBanker(ctx, null))
                .then(Commands.argument("bank_name", StringArgumentType.greedyString())
                        .executes(ctx -> enableBanker(ctx, StringArgumentType.getString(ctx, "bank_name"))));
        bank.then(Commands.literal("enable")
                .requires(Right.NPCS::has)
                .then(npcEnable));

        // bank disable <npc_id>
        bank.then(Commands.literal("disable")
                .requires(Right.NPCS::has)
                .then(Commands.argument("npc_id", ResourceLocationArgument.id())
                        .suggests(NPC_IDS)
                        .executes(StoryNpcsCommands::disableBanker)));

        // bank share <owner> PRIVATE | SHARED [memberUuidCsv] — configures a
        // vault's access policy through the canonical bank-access mutation.
        var shareOwner = Commands.argument("owner", EntityArgument.player())
                .then(Commands.argument("policy", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                List.of("PRIVATE", "SHARED"), b))
                        .executes(ctx -> shareBankAccess(ctx, null))
                        .then(Commands.argument("members", StringArgumentType.greedyString())
                                .executes(ctx -> shareBankAccess(ctx,
                                        StringArgumentType.getString(ctx, "members")))));
        bank.then(Commands.literal("share")
                .requires(Right.PLAYERS::has)
                .then(shareOwner));

        return bank;
    }

    /** Attaches every action literal subtree under a condition leaf. */
    private static void attachRuleActions(
            com.mojang.brigadier.builder.ArgumentBuilder<CommandSourceStack, ?> leaf,
            String cond, String condOp) {
        if (leaf == null) return;

        var sendMessage = Commands.literal("send_message")
                .then(Commands.argument("text", StringArgumentType.greedyString())
                        .executes(ctx -> addNpcRule(ctx, cond, condOp, "send_message")));
        leaf.then(sendMessage);

        var addThreat = Commands.literal("add_threat")
                .executes(ctx -> addNpcRule(ctx, cond, condOp, "add_threat"))
                .then(Commands.argument("amount",
                                com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0.0))
                        .executes(ctx -> addNpcRule(ctx, cond, condOp, "add_threat")));
        leaf.then(addThreat);

        var shoutAlert = Commands.literal("shout_alert")
                .then(Commands.argument("radius",
                                com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(1.0, 64.0))
                        .then(Commands.argument("message", StringArgumentType.greedyString())
                                .executes(ctx -> addNpcRule(ctx, cond, condOp, "shout_alert"))));
        leaf.then(shoutAlert);

        var yieldCombat = Commands.literal("yield_combat")
                .executes(ctx -> addNpcRule(ctx, cond, condOp, "yield_combat"))
                .then(Commands.argument("fraction",
                                com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0.0, 1.0))
                        .executes(ctx -> addNpcRule(ctx, cond, condOp, "yield_combat"))
                        .then(Commands.argument("dialogue", StringArgumentType.greedyString())
                                .executes(ctx -> addNpcRule(ctx, cond, condOp, "yield_combat"))));
        leaf.then(yieldCombat);

        var changeStance = Commands.literal("change_stance")
                .then(Commands.argument("stance", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                List.of("passive", "retaliate_only", "defensive", "guard", "aggressive"), b))
                        .executes(ctx -> addNpcRule(ctx, cond, condOp, "change_stance")));
        leaf.then(changeStance);

        var adjustFaction = Commands.literal("adjust_faction")
                .then(Commands.argument("faction_id", ResourceLocationArgument.id())
                        .suggests(FACTION_IDS)
                        .then(Commands.argument("delta", IntegerArgumentType.integer())
                                .executes(ctx -> addNpcRule(ctx, cond, condOp, "adjust_faction"))));
        leaf.then(adjustFaction);
    }

    public static Path definitionsDir(net.minecraft.server.MinecraftServer server) {
        return server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .resolve("storynpcs").resolve("definitions");
    }

    /**
     * Loads the YAML into a staging registry and swaps it in only when it is
     * valid, so a typo never costs the definitions that are already running.
     */
    public static com.storynpcs.domain.common.ValidationResult reloadDefinitions(
            net.minecraft.server.MinecraftServer server, StoryNpcs mod) throws java.io.IOException {
        DefinitionRegistry staging = new DefinitionRegistry();
        var stagingLoader = new com.storynpcs.yaml.YamlDefinitionLoader(staging);
        var result = stagingLoader.loadDirectory(definitionsDir(server));
        if (!result.isValid()) {
            // Also a file with an error is a version: somebody may want to see what they changed.
            mod.getApplicationService().fileHistory().found(stagingLoader.filesSeen());
            return result;
        }
        mod.getRegistry().copyFrom(staging);
        mod.getLoader().takeOver(stagingLoader);
        mod.getSkinSync().refresh(server);
        mod.getApplicationService().fileHistory().found(
                com.storynpcs.lifecycle.WorldLifecycleHandler.filesOfWorld(mod));
        // Sessions pinned to reloaded dialogue definitions are re-evaluated:
        // vanished/broken/now-unavailable dialogues close; survivors rebind.
        mod.getApplicationService().notifyDialogueDefinitionsReloaded();
        mod.getApplicationService().notifyRecipesLoaded("reload");
        // Edited YAML reaches the scripts and the NPCs already standing in the world.
        mod.getScriptRuntime().reload(mod.getRegistry().getAllScripts());
        for (ServerLevel level : server.getAllLevels()) {
            for (var entity : com.google.common.collect.Lists.newArrayList(level.getAllEntities())) {
                if (entity instanceof StoryNpcEntity npc) {
                    npc.applyDefinition();
                }
            }
        }
        return result;
    }

    private static int reload(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        source.sendSuccess(() -> Component.translatable("command.storynpcs.reloading_yaml_definitions"), true);

        StoryNpcs mod = mod(ctx);

        try {
            var result = reloadDefinitions(source.getServer(), mod);
            if (result.isValid()) {
                // Surface diagnostics to online ops too — a reload run by one admin shouldn't
                // leave the others blind to warnings.
                mod.setLastLoadDiagnostics(result);
                source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.definitions_reloaded_successfully", result.formatReport(10)), true);
                return 1;
            } else {
                mod.setLastLoadDiagnostics(result);
                source.sendFailure(Component.translatableEscape("command.storynpcs.validation_errors_during_reload_previous_definitions", result.formatReport(10)));
                source.sendSystemMessage(com.storynpcs.network.WorldHistory.hint());
                // Other online ops get a heads-up too — sendFailure only reaches the caller
                Component summary = Component.translatableEscape("command.storynpcs.reload_by_failed_validation_error_s",
                    source.getTextName(), result.getErrors().size());
                for (var p : source.getServer().getPlayerList().getPlayers()) {
                    if (Right.ADMIN.has(p) && p != source.getEntity()) {
                        p.sendSystemMessage(summary);
                    }
                }
                return 0;
            }
        } catch (Exception e) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.error_during_reload_previous_definitions_retained", e.getMessage()));
            return 0;
        }
    }

    static NamespacedId getNamespacedId(CommandContext<CommandSourceStack> ctx, String argName) {
        ResourceLocation loc = ResourceLocationArgument.getId(ctx, argName);
        return CommandSuggestionEngine.parseId(loc.toString())
                .orElse(NamespacedId.of(loc.getNamespace(), loc.getPath()));
    }

    // NPC Handlers
    private static int listNpcs(CommandContext<CommandSourceStack> ctx) {
        DefinitionRegistry reg = mod(ctx).getRegistry();
        Collection<NpcDefinition> npcs = reg.getAllNpcs();
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.storynpcs_loaded", npcs.size()), false);
        for (NpcDefinition npc : npcs) {
            // One click on an entry opens its info + action buttons — no retyping the id
            MutableComponent line = clickable(
                    String.format(" - %s ('%s') [Faction: %s, Dialogue: %s]",
                            npc.getId(), npc.getDisplay().getName(), npc.getFactionId(), npc.getDialogueId()),
                    "/storynpcs npc info " + npc.getId(), ClickEvent.Action.RUN_COMMAND,
                    "Click to view " + npc.getId() + " details and actions");
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return npcs.size();
    }

    private static int infoNpc(CommandContext<CommandSourceStack> ctx) {
        NamespacedId id = getNamespacedId(ctx, "npc_id");
        DefinitionRegistry reg = mod(ctx).getRegistry();
        var npcOpt = reg.getNpc(id);
        if (npcOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found", id));
            return 0;
        }
        NpcDefinition npc = npcOpt.get();
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.npc", npc.getId()), false);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.display_title_skin",
                    npc.getDisplay().getName(), npc.getDisplay().getTitle(), npc.getDisplay().getSkinTexture()), false);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.stats_health_damage_speed",
                    String.format("%.1f", npc.getStats().getMaxHealth()), String.format("%.1f", npc.getStats().getAttackDamage()), String.format("%.2f", npc.getStats().getMovementSpeed())), false);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.ai_range_doorinteract",
                    npc.getAi().getMovementType(), npc.getAi().getWalkingRange(), npc.getAi().isDoorInteract()), false);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.dialogue_faction", npc.getDialogueId(), npc.getFactionId()), false);
        // Action row — one click instead of retyping the id into spawn/set/despawn/delete
        if (Right.NPCS.has(ctx.getSource())) {
            MutableComponent actions = Component.literal(" §7[ ")
                    .append(clickable("§aSpawn Here", "/storynpcs npc spawn " + id,
                            ClickEvent.Action.RUN_COMMAND, "Spawn '" + id + "' at your position"))
                    .append(Component.literal(" §7| "))
                    .append(clickable("§bSet Dialogue", "/storynpcs npc set dialogue " + id + " ",
                            ClickEvent.Action.SUGGEST_COMMAND, "Assign dialogue to '" + id + "'"))
                    .append(Component.literal(" §7| "))
                    .append(clickable("§dSet Faction", "/storynpcs npc set faction " + id + " ",
                            ClickEvent.Action.SUGGEST_COMMAND, "Assign faction to '" + id + "'"))
                    .append(Component.literal(" §7| "))
                    .append(clickable("§eDespawn", "/storynpcs npc despawn " + id + " ",
                            ClickEvent.Action.SUGGEST_COMMAND, "Despawn in-world '" + id + "' entities (choose radius)"))
                    .append(Component.literal(" §7| "))
                    .append(clickable("§cDelete", "/storynpcs npc delete " + id,
                            ClickEvent.Action.SUGGEST_COMMAND, "Delete '" + id + "' definition (confirm with Enter)"))
                    .append(Component.literal(" §7]"));
            ctx.getSource().sendSuccess(() -> actions, false);
        }
        return 1;
    }

    static void refreshLoadedEntities(CommandSourceStack source, NamespacedId id) {
        if (source == null || source.getServer() == null || id == null) return;
        for (ServerLevel level : source.getServer().getAllLevels()) {
            for (net.minecraft.world.entity.Entity entity : level.getAllEntities()) {
                if (entity instanceof StoryNpcEntity npc && id.toString().equals(npc.getDefinitionId())) {
                    npc.applyDefinition();
                }
            }
        }
    }

    private static int setNpcName(CommandContext<CommandSourceStack> ctx) {
        NamespacedId npcId = getNamespacedId(ctx, "npc_id");
        String value = StringArgumentType.getString(ctx, "value").trim();
        StoryNpcs mod = mod(ctx);
        var npcOpt = mod.getRegistry().getNpc(npcId);
        if (npcOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found_2", npcId));
            return 0;
        }
        var result = mutateNpc(ctx, mod.getApplicationService(), npcId, def -> def.getDisplay().setName(value));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        refreshLoadedEntities(ctx.getSource(), npcId);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.set_name_of_to_persisted_to", npcId, value), true);
        return 1;
    }

    /**
     * {@code npc set name <id> random <culture>} — server-side seeded Markov
     * generation applied through the canonical mutation path (#123).
     */
    private static int randomizeNpcName(CommandContext<CommandSourceStack> ctx) {
        NamespacedId npcId = getNamespacedId(ctx, "npc_id");
        StoryNpcs mod = mod(ctx);
        var server = ctx.getSource().getServer();
        var service = mod != null && server != null
                ? mod.getNameGenerationService(server) : null;
        if (service == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.name_generation_is_unavailable_on_this"));
            return 0;
        }
        var cultureId = NamespacedId.of(ctx.getArgument("culture", net.minecraft.resources.ResourceLocation.class).toString());
        if (!service.cultures().contains(cultureId)) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.unknown_name_culture_available",
                    cultureId, service.cultures().stream()
                            .map(NamespacedId::asString).sorted()
                            .collect(java.util.stream.Collectors.joining(", "))));
            return 0;
        }
        var npcOpt = mod.getRegistry().getNpc(npcId);
        if (npcOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found_2", npcId));
            return 0;
        }
        var suggested = service.suggest(cultureId, ctx.getSource().getLevel().getGameTime());
        if (suggested.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.culture_produced_no_name_check_its", cultureId));
            return 0;
        }
        var result = mutateNpc(ctx, mod.getApplicationService(), npcId,
                def -> def.getDisplay().setName(suggested.get()));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        refreshLoadedEntities(ctx.getSource(), npcId);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.named_culture_persisted_to_yaml", npcId, suggested.get(), cultureId), true);
        return 1;
    }

    private static int setNpcTitle(CommandContext<CommandSourceStack> ctx) {
        NamespacedId npcId = getNamespacedId(ctx, "npc_id");
        String value = StringArgumentType.getString(ctx, "value").trim();
        StoryNpcs mod = mod(ctx);
        var npcOpt = mod.getRegistry().getNpc(npcId);
        if (npcOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found_2", npcId));
            return 0;
        }
        var result = mutateNpc(ctx, mod.getApplicationService(), npcId, def -> def.getDisplay().setTitle(value));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        refreshLoadedEntities(ctx.getSource(), npcId);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.set_title_of_to_persisted_to", npcId, value), true);
        return 1;
    }

    private static int setNpcSkin(CommandContext<CommandSourceStack> ctx) {
        NamespacedId npcId = getNamespacedId(ctx, "npc_id");
        // Quotes were needed around an id in older versions.
        String texture = StringArgumentType.getString(ctx, "texture").replace("\"", "").trim();
        StoryNpcs mod = mod(ctx);
        var npcOpt = mod.getRegistry().getNpc(npcId);
        if (npcOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found_2", npcId));
            return 0;
        }
        var result = mutateNpc(ctx, mod.getApplicationService(), npcId, def -> {
            // One that was painted in this world goes by its short id, such as storynpcs:guard.
            var painted = NamespacedId.parse(texture).filter(mod.getSkinSync().store().ids()::contains);
            if (painted.isPresent()) {
                def.getDisplay().setSkinPainted(painted.get().toString());
            } else {
                def.getDisplay().setSkinTexture(texture);
                def.getDisplay().setSkinSource(com.storynpcs.domain.npc.NpcDisplay.SkinSource.TEXTURE);
            }
        });
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        refreshLoadedEntities(ctx.getSource(), npcId);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.set_skin_of_to_persisted_to", npcId, texture), true);
        return 1;
    }

    private static int setNpcHealth(CommandContext<CommandSourceStack> ctx) {
        NamespacedId npcId = getNamespacedId(ctx, "npc_id");
        double value = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "value");
        StoryNpcs mod = mod(ctx);
        var npcOpt = mod.getRegistry().getNpc(npcId);
        if (npcOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found_2", npcId));
            return 0;
        }
        var result = mutateNpc(ctx, mod.getApplicationService(), npcId, def -> def.getStats().setMaxHealth(value));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        refreshLoadedEntities(ctx.getSource(), npcId);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.set_health_of_to_persisted_to", npcId, String.format("%.1f", value)), true);
        return 1;
    }

    private static int setNpcDamage(CommandContext<CommandSourceStack> ctx) {
        NamespacedId npcId = getNamespacedId(ctx, "npc_id");
        double value = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "value");
        StoryNpcs mod = mod(ctx);
        var npcOpt = mod.getRegistry().getNpc(npcId);
        if (npcOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found_2", npcId));
            return 0;
        }
        var result = mutateNpc(ctx, mod.getApplicationService(), npcId, def -> def.getStats().setAttackDamage(value));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        refreshLoadedEntities(ctx.getSource(), npcId);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.set_attack_damage_of_to_persisted", npcId, String.format("%.1f", value)), true);
        return 1;
    }

    private static int setNpcSpeed(CommandContext<CommandSourceStack> ctx) {
        NamespacedId npcId = getNamespacedId(ctx, "npc_id");
        double value = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "value");
        StoryNpcs mod = mod(ctx);
        var npcOpt = mod.getRegistry().getNpc(npcId);
        if (npcOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found_2", npcId));
            return 0;
        }
        var result = mutateNpc(ctx, mod.getApplicationService(), npcId, def -> def.getStats().setMovementSpeed(value));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        refreshLoadedEntities(ctx.getSource(), npcId);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.set_speed_of_to_persisted_to", npcId, String.format("%.2f", value)), true);
        return 1;
    }

    private static int setNpcRange(CommandContext<CommandSourceStack> ctx) {
        NamespacedId npcId = getNamespacedId(ctx, "npc_id");
        int value = IntegerArgumentType.getInteger(ctx, "value");
        StoryNpcs mod = mod(ctx);
        var npcOpt = mod.getRegistry().getNpc(npcId);
        if (npcOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found_2", npcId));
            return 0;
        }
        var result = mutateNpc(ctx, mod.getApplicationService(), npcId, def -> def.getAi().setWalkingRange(value));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        refreshLoadedEntities(ctx.getSource(), npcId);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.set_walking_range_of_to_persisted", npcId, value), true);
        return 1;
    }

    private static int setNpcMovement(CommandContext<CommandSourceStack> ctx) {
        NamespacedId npcId = getNamespacedId(ctx, "npc_id");
        String typeStr = StringArgumentType.getString(ctx, "type").toUpperCase();
        com.storynpcs.domain.npc.NpcAi.MovementType type;
        try {
            type = com.storynpcs.domain.npc.NpcAi.MovementType.valueOf(typeStr);
        } catch (IllegalArgumentException e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.invalid_movement_type_valid_standing_wandering", typeStr));
            return 0;
        }
        StoryNpcs mod = mod(ctx);
        var npcOpt = mod.getRegistry().getNpc(npcId);
        if (npcOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found_2", npcId));
            return 0;
        }
        var result = mutateNpc(ctx, mod.getApplicationService(), npcId, def -> def.getAi().setMovementType(type));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        refreshLoadedEntities(ctx.getSource(), npcId);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.set_movement_of_to_persisted_to", npcId, type), true);
        return 1;
    }

    private static int setNpcStance(CommandContext<CommandSourceStack> ctx) {
        NamespacedId npcId = getNamespacedId(ctx, "npc_id");
        String stanceStr = StringArgumentType.getString(ctx, "type").toUpperCase();
        com.storynpcs.domain.npc.TacticalStance stance;
        try {
            stance = com.storynpcs.domain.npc.TacticalStance.valueOf(stanceStr);
        } catch (IllegalArgumentException e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.invalid_tactical_stance_valid_passive_neutral", stanceStr));
            return 0;
        }
        StoryNpcs mod = mod(ctx);
        var npcOpt = mod.getRegistry().getNpc(npcId);
        if (npcOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found_2", npcId));
            return 0;
        }
        var result = mutateNpc(ctx, mod.getApplicationService(), npcId, def -> def.getAi().setTacticalStance(stance));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        refreshLoadedEntities(ctx.getSource(), npcId);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.set_tactical_stance_of_to_persisted", npcId, stance), true);
        return 1;
    }

    // ── P9-3 parity handlers ─────────────────────────────────────────────────

    /** {@code npc set marks <npc_id> clear|<color> [quest_id]} — canonical definition marks. */
    private static int setNpcMarks(CommandContext<CommandSourceStack> ctx, String colorArg, NamespacedId quest) {
        NamespacedId npcId = getNamespacedId(ctx, "npc_id");
        StoryNpcs mod = mod(ctx);
        if (mod.getRegistry().getNpc(npcId).isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found_2", npcId));
            return 0;
        }
        List<com.storynpcs.domain.npc.NpcMark> marks;
        if (colorArg == null) {
            marks = List.of();
        } else {
            int color;
            try {
                color = colorArg.startsWith("#") || colorArg.startsWith("0x")
                        ? Integer.decode(colorArg) : Integer.parseInt(colorArg);
            } catch (NumberFormatException bad) {
                ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.invalid_mark_color_decimal_hex_or", colorArg));
                return 0;
            }
            // Type 1 is "!". This command used to write type 0, which draws nothing.
            var mark = new com.storynpcs.domain.npc.NpcMark(1, color & 0xFFFFFF, "!");
            mark.setQuest(quest);
            marks = List.of(mark);
        }
        var finalMarks = marks;
        var result = mutateNpc(ctx, mod.getApplicationService(), npcId,
                def -> def.setMarks(finalMarks));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.mark_update_rejected", result.formatReport(5)));
            return 0;
        }
        refreshLoadedEntities(ctx.getSource(), npcId);
        var applied = marks;
        ctx.getSource().sendSuccess(() -> Component.literal(applied.isEmpty()
                ? "[StoryNPCs] Cleared marks on " + npcId
                : "[StoryNPCs] Set mark color on " + npcId), true);
        return 1;
    }

    /** {@code npc set visibility <npc_id> <0|1|2>} — authored display visibility. */
    private static int setNpcVisibility(CommandContext<CommandSourceStack> ctx) {
        NamespacedId npcId = getNamespacedId(ctx, "npc_id");
        int mode = IntegerArgumentType.getInteger(ctx, "mode");
        StoryNpcs mod = mod(ctx);
        if (mod.getRegistry().getNpc(npcId).isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found_2", npcId));
            return 0;
        }
        var result = mutateNpc(ctx, mod.getApplicationService(), npcId,
                def -> def.getDisplay().setVisibility(mode));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.visibility_update_rejected", result.formatReport(5)));
            return 0;
        }
        refreshLoadedEntities(ctx.getSource(), npcId);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.set_visibility_of_to", npcId, mode), true);
        return 1;
    }

    /** Every loaded NPC of one definition, as a snapshot that is safe to edit while iterating. */
    static List<StoryNpcEntity> loadedNpcs(ServerLevel level, NamespacedId npcId) {
        List<StoryNpcEntity> found = new java.util.ArrayList<>();
        for (var entity : level.getAllEntities()) {
            if (entity instanceof StoryNpcEntity npc && npcId.toString().equals(npc.getDefinitionId())) {
                found.add(npc);
            }
        }
        return found;
    }

    /** {@code npc home <npc_id>} — reset start/home position to current entity spot. */
    private static int setNpcHome(CommandContext<CommandSourceStack> ctx) {
        NamespacedId npcId = getNamespacedId(ctx, "npc_id");
        var level = ctx.getSource().getLevel();
        var found = loadedNpcs(level, npcId);
        if (found.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.no_loaded_entity_for_spawn_it", npcId));
            return 0;
        }
        int count = 0;
        for (var entity : found) {
            entity.setStartPosition(entity.blockPosition());
            count++;
        }
        final int n = count;
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.reset_home_position_for_entity_ies", n, npcId), true);
        return n;
    }

    /** {@code npc respawn <npc_id>} — despawn live entities then re-spawn at source pos. */
    private static int respawnNpc(CommandContext<CommandSourceStack> ctx) {
        NamespacedId npcId = getNamespacedId(ctx, "npc_id");
        if (mod(ctx).getRegistry().getNpc(npcId).isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_definition_not_found", npcId));
            return 0;
        }
        var level = ctx.getSource().getLevel();
        var position = ctx.getSource().getPosition();
        int removed = 0;
        for (var live : loadedNpcs(level, npcId)) {
            live.discard();
            removed++;
        }
        var entity = com.storynpcs.entity.StoryNpcRegistry.STORY_NPC.get().create(level);
        if (entity == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.failed_to_create_npc_entity"));
            return 0;
        }
        entity.setPos(position.x, position.y, position.z);
        entity.setDefinitionId(npcId.toString());
        entity.setStartPosition(entity.blockPosition());
        level.addFreshEntity(entity);
        final int n = removed;
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.respawned_despawned_prior_entity_ies", npcId, n), true);
        return 1;
    }

    // ── P9-3 clone-template handlers ─────────────────────────────────────────

    /** {@code template capture <template_id> <npc_id>} — clone/add parity. */
    private static int captureTemplate(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        var service = mod != null ? mod.getApplicationService() : null;
        if (service == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var templateId = NamespacedId.of(
                ResourceLocationArgument.getId(ctx, "template_id").toString());
        var npcId = NamespacedId.of(
                ResourceLocationArgument.getId(ctx, "npc_id").toString());
        var def = mod.getRegistry().getNpc(npcId).orElse(null);
        if (def == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_definition_not_found", npcId));
            return 0;
        }
        var template = new com.storynpcs.creator.template.NpcTemplate();
        template.setId(templateId);
        // Detach through the serde round-trip so the template never aliases the
        // live definition's mutable facets.
        var detached = com.storynpcs.domain.npc.NpcDefinitionSerde.fromJson(
                com.storynpcs.domain.npc.NpcDefinitionSerde.toJson(def)).orElse(null);
        if (detached == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.npc_definition_failed_to_snapshot"));
            return 0;
        }
        template.setDefinition(detached);
        var result = service.saveTemplate(
                commandMutationRequest(ctx, service, "template", "replace", templateId), template);
        if (!result.applied()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.template_capture_rejected", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.captured_as_template", npcId, templateId), true);
        return 1;
    }

    /** {@code template spawn <template_id> [pos] [name]} — clone/spawn parity. */
    private static int spawnTemplate(CommandContext<CommandSourceStack> ctx, Vec3 pos, String displayName) {
        var mod = modOrNull(ctx);
        var service = mod != null ? mod.getApplicationService() : null;
        if (service == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var templateId = NamespacedId.of(
                ResourceLocationArgument.getId(ctx, "template_id").toString());
        var template = mod.getRegistry().getTemplate(templateId).orElse(null);
        if (template == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.template_not_found", templateId));
            return 0;
        }
        Vec3 spawnPos = pos != null ? pos : ctx.getSource().getPosition();
        // Derived NPC id: template-<hash> — deterministic, namespaced, collision-checked.
        var npcId = NamespacedId.of(templateId + "_clone_" + Integer.toHexString(
                java.util.Objects.hash(spawnPos.x, spawnPos.y, spawnPos.z, displayName)));
        var definition = template.instantiate(npcId);
        if (displayName != null) {
            definition.getDisplay().setName(displayName);
        }
        var create = service.createNpc(
                commandMutationRequest(ctx, service, "npc", "create", npcId), definition);
        if (!create.applied()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.clone_spawn_rejected", create.formatReport(5)));
            return 0;
        }
        int spawned = spawnNpcEntity(ctx, mod, service, npcId, spawnPos);
        if (spawned > 0) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.spawned_at",
                    npcId, String.format("%.1f", spawnPos.x), String.format("%.1f", spawnPos.y),
                    String.format("%.1f", spawnPos.z)), true);
        }
        return spawned;
    }

    /** {@code template grid <template_id> <length> <width> [pos]} — bounded clone grid. */
    private static int gridTemplate(CommandContext<CommandSourceStack> ctx, Vec3 pos) {
        var mod = modOrNull(ctx);
        var service = mod != null ? mod.getApplicationService() : null;
        if (service == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        int length = IntegerArgumentType.getInteger(ctx, "length");
        int width = IntegerArgumentType.getInteger(ctx, "width");
        if ((long) length * width > 16) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.grid_too_large_length_width_must"));
            return 0;
        }
        var templateId = NamespacedId.of(
                ResourceLocationArgument.getId(ctx, "template_id").toString());
        var template = mod.getRegistry().getTemplate(templateId).orElse(null);
        if (template == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.template_not_found", templateId));
            return 0;
        }
        Vec3 base = pos != null ? pos : ctx.getSource().getPosition();
        int spawned = 0;
        for (int x = 0; x < length; x++) {
            for (int z = 0; z < width; z++) {
                var cell = new Vec3(base.x + x, base.y, base.z + z);
                var npcId = NamespacedId.of(templateId + "_grid_" + x + "_" + z + "_"
                        + Integer.toHexString(java.util.Objects.hash(base.x, base.z)));
                var definition = template.instantiate(npcId);
                var create = service.createNpc(
                        commandMutationRequest(ctx, service, "npc", "create", npcId), definition);
                if (create.applied()
                        && spawnNpcEntity(ctx, mod, service, npcId, cell) > 0) {
                    spawned++;
                }
            }
        }
        final int n = spawned;
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.spawned_clone_s_for", n, (length * width), templateId), true);
        return n;
    }

    private static int spawnNpcEntity(CommandContext<CommandSourceStack> ctx, StoryNpcs mod,
                                      com.storynpcs.service.StoryNpcsApplicationService service,
                                      NamespacedId npcId, Vec3 pos) {
        var level = ctx.getSource().getLevel();
        var entity = com.storynpcs.entity.StoryNpcRegistry.STORY_NPC.get().create(level);
        if (entity == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.failed_to_create_npc_entity"));
            return 0;
        }
        entity.setPos(pos.x, pos.y, pos.z);
        entity.setDefinitionId(npcId.toString());
        entity.setStartPosition(entity.blockPosition());
        level.addFreshEntity(entity);
        return 1;
    }

    // ── P9-3 dialogue/faction/follower handlers ───────────────────────

    /** {@code dialogue markread|unmarkread <dialogue_id> <player>} — visit-marker parity. */
    private static int dialogueMarkRead(CommandContext<CommandSourceStack> ctx, boolean mark) {
        var mod = modOrNull(ctx);
        var service = mod != null ? mod.getApplicationService() : null;
        if (service == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var dialogueId = NamespacedId.of(
                ResourceLocationArgument.getId(ctx, "dialogue_id").toString());
        ServerPlayer subject;
        try {
            subject = EntityArgument.getPlayer(ctx, "player");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.player_not_found"));
            return 0;
        }
        var actorUuid = ctx.getSource().getEntity() instanceof ServerPlayer actor ? actor.getUUID() : null;
        var request = new com.storynpcs.service.PlayerProgressionActionRequest(
                mark ? "dialogue.mark.read" : "dialogue.mark.clear",
                // "player" would limit an operator to their own read state.
                "command", actorUuid, subject.getUUID(),
                java.util.UUID.randomUUID(), Right.PLAYERS.has(ctx.getSource()) ? 2 : 0);
        var result = mark
                ? service.markDialogueRead(request, dialogueId)
                : service.clearDialogueReadMarkers(request, dialogueId);
        if (!result.applied()) {
            String reason = result.decision() != null ? result.decision().message() : "not applicable";
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.text", reason));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.read_state_on_for",
                    (mark ? "Marked" : "Cleared"), dialogueId, subject.getScoreboardName()), true);
        return 1;
    }

    /** {@code faction reset <faction_id> [player]} — standing back to authored default. */
    private static int resetFaction(CommandContext<CommandSourceStack> ctx, ServerPlayer targetPlayer) {
        ServerPlayer player = resolvePlayer(ctx, targetPlayer);
        if (player == null) return 0;
        var id = getNamespacedId(ctx, "faction_id");
        var mod = mod(ctx);
        var faction = mod.getRegistry().getFaction(id).orElse(null);
        if (faction == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.faction_not_found", id));
            return 0;
        }
        var service = mod.getApplicationService();
        var actorUuid = ctx.getSource().getEntity() instanceof ServerPlayer actor ? actor.getUUID() : null;
        var request = com.storynpcs.service.FactionProgressionMutationRequest.set(
                "command", actorUuid, player.getUUID(), id, faction.getDefaultPoints(),
                service.currentFactionProgressionRevision(player.getUUID()), java.util.UUID.randomUUID(),
                Right.PLAYERS.has(ctx.getSource()) ? 2 : 0);
        var result = service.mutateFactionProgression(request);
        if (!result.applied()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.failed_to_reset_faction_standing", result.formatReport()));
            return 0;
        }
        var target = player;
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.reset_faction_standing_to_default_for",
                    id, faction.getDefaultPoints(), target.getScoreboardName()), true);
        return 1;
    }

    /** {@code faction remove <faction_id> [player]} — drop the standing entry. */
    private static int removeFaction(CommandContext<CommandSourceStack> ctx, ServerPlayer targetPlayer) {
        ServerPlayer player = resolvePlayer(ctx, targetPlayer);
        if (player == null) return 0;
        var id = getNamespacedId(ctx, "faction_id");
        var service = mod(ctx).getApplicationService();
        var actorUuid = ctx.getSource().getEntity() instanceof ServerPlayer actor ? actor.getUUID() : null;
        var request = com.storynpcs.service.FactionProgressionMutationRequest.remove(
                "command", actorUuid, player.getUUID(), id,
                service.currentFactionProgressionRevision(player.getUUID()), java.util.UUID.randomUUID(),
                Right.PLAYERS.has(ctx.getSource()) ? 2 : 0);
        var result = service.mutateFactionProgression(request);
        if (!result.applied()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.failed_to_remove_faction_entry", result.formatReport()));
            return 0;
        }
        var target = player;
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.removed_faction_entry_for", id, target.getScoreboardName()), true);
        return 1;
    }

    static ServerPlayer resolvePlayer(CommandContext<CommandSourceStack> ctx, ServerPlayer target) {
        if (target != null) return target;
        if (ctx.getSource().getEntity() instanceof ServerPlayer sp) return sp;
        ctx.getSource().sendFailure(Component.translatable("command.storynpcs.player_must_be_specified_when_executed"));
        return null;
    }

    // ── P9-4 remote admin handlers (target SPacketRemote*) ──────────────────

    /**
     * Resolve a remote-op target: the entity must be loaded in the caller's
     * own level — cross-dimension and unloaded targets are refused before any
     * mutation, which is the "global actions cannot mutate an unloaded or
     * wrong-world target" contract.
     */
    private static com.storynpcs.entity.StoryNpcEntity resolveRemoteTarget(
            CommandContext<CommandSourceStack> ctx, String op) {
        var uuid = net.minecraft.commands.arguments.UuidArgument.getUuid(ctx, "entity_uuid");
        var entity = ctx.getSource().getLevel().getEntity(uuid);
        if (!(entity instanceof com.storynpcs.entity.StoryNpcEntity npc)) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.remote_target_unloaded_no_loaded_storynpc", uuid));
            return null;
        }
        return npc;
    }

    private static void auditRemote(CommandContext<CommandSourceStack> ctx, String op,
                                    com.storynpcs.entity.StoryNpcEntity npc, String outcome) {
        var mod = modOrNull(ctx);
        if (mod == null) return;
        var operator = ctx.getSource().getEntity() instanceof ServerPlayer sp ? sp.getUUID() : null;
        mod.getEventPublisher().publish(new com.storynpcs.api.event.RemoteAdminAuditEvent(
                op, operator, npc.getDefinitionId() + "@" + npc.blockPosition().toShortString(),
                outcome));
    }

    /** {@code remote freeze <entity_uuid>} — toggle no-AI on a loaded NPC. */
    private static int remoteFreeze(CommandContext<CommandSourceStack> ctx) {
        var npc = resolveRemoteTarget(ctx, "freeze");
        if (npc == null) return 0;
        boolean frozen = !npc.isNoAi();
        npc.setNoAi(frozen);
        auditRemote(ctx, "remote.freeze", npc, frozen ? "frozen" : "unfrozen");
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.text_5",
                    (frozen ? "Froze" : "Unfroze"), npc.getDefinitionId()), true);
        return 1;
    }

    /** {@code remote delete <entity_uuid>} — discard a loaded NPC entity. */
    private static int remoteDelete(CommandContext<CommandSourceStack> ctx) {
        var npc = resolveRemoteTarget(ctx, "delete");
        if (npc == null) return 0;
        var label = npc.getDefinitionId();
        npc.discard();
        auditRemote(ctx, "remote.delete", npc, "discarded");
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.deleted_remote_npc_entity_of", label), true);
        return 1;
    }

    /** {@code remote reset <entity_uuid>} — respawn a loaded NPC at its start pos. */
    private static int remoteReset(CommandContext<CommandSourceStack> ctx) {
        var npc = resolveRemoteTarget(ctx, "reset");
        if (npc == null) return 0;
        var fresh = com.storynpcs.runtime.actor.NpcRemote.reset(modOrNull(ctx), npc);
        if (fresh == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.failed_to_create_npc_entity"));
            return 0;
        }
        var defId = fresh.getDefinitionId();
        var start = fresh.homePosition();
        auditRemote(ctx, "remote.reset", fresh, "respawned at start");
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.reset_remote_npc_to", defId, start.toShortString()), true);
        return 1;
    }

    /** {@code remote tp <entity_uuid>} — teleport a loaded NPC to the operator. */
    private static int remoteTeleport(CommandContext<CommandSourceStack> ctx) {
        var npc = resolveRemoteTarget(ctx, "tp");
        if (npc == null) return 0;
        var pos = ctx.getSource().getPosition();
        npc.teleportTo(pos.x, pos.y, pos.z);
        auditRemote(ctx, "remote.tp", npc, "teleported to operator");
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.teleported_to_the_command_source", npc.getDefinitionId()), true);
        return 1;
    }

    /** {@code remote list [radius]} — bounded loaded-NPC listing near the source. */
    private static int remoteList(CommandContext<CommandSourceStack> ctx, int radius) {
        var level = ctx.getSource().getLevel();
        var origin = ctx.getSource().getPosition();
        var box = new net.minecraft.world.phys.AABB(
                origin.x - radius, level.getMinBuildHeight(), origin.z - radius,
                origin.x + radius, level.getMaxBuildHeight(), origin.z + radius);
        int found = 0;
        for (var entity : level.getEntitiesOfClass(
                com.storynpcs.entity.StoryNpcEntity.class, box)) {
            ctx.getSource().sendSuccess(() -> Component.literal(
                    "  " + entity.getUUID() + " " + entity.getDefinitionId()
                            + " @ " + entity.blockPosition().toShortString()), false);
            found++;
        }
        final int n = found;
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.loaded_npc_entity_ies_within_blocks", n, radius), false);
        return n;
    }

    // ── P9-4 player-data admin handlers (target SPacketPlayerData*) ─────────

    /** {@code playerdata read [player]} — detached progression summary. */
    private static int playerDataRead(CommandContext<CommandSourceStack> ctx, ServerPlayer target) {
        var subject = resolvePlayer(ctx, target);
        if (subject == null) return 0;
        var service = mod(ctx).getApplicationService();
        var actorUuid = ctx.getSource().getEntity() instanceof ServerPlayer actor ? actor.getUUID() : null;
        var result = service.adminReadPlayerData(
                new com.storynpcs.service.PlayerProgressionActionRequest(
                        "playerdata.read",
                        actorUuid != null && actorUuid.equals(subject.getUUID()) ? "player" : "command",
                        actorUuid, subject.getUUID(), UUID.randomUUID(),
                        Right.PLAYERS.has(ctx.getSource()) ? 2 : 0));
        if (!result.applied()) {
            String reason = result.authorization().decision() != null
                    ? result.authorization().decision().message() : "read denied";
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.text", reason));
            return 0;
        }
        var s = result.summary();
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.player_data_for_factions_quests_dialoguevisits",
                    subject.getScoreboardName(), s.factionEntries(), s.questEntries(), s.dialogueVisits(), s.pendingMail(), s.questRevision(), s.factionRevision()), false);
        return 1;
    }

    /** {@code npc gift reset <npc_id> [player]}: a gift given once or daily can be had again. */
    private static int resetGift(CommandContext<CommandSourceStack> ctx, ServerPlayer target) {
        var subject = resolvePlayer(ctx, target);
        if (subject == null) return 0;
        var npcId = NamespacedId.of(ResourceLocationArgument.getId(ctx, "npc_id").toString());
        if (!mod(ctx).getApplicationService().forgetGift(subject.getUUID(), npcId)) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.gift_not_taken",
                    subject.getScoreboardName(), npcId.toString()));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.gift_reset",
                subject.getScoreboardName(), npcId.toString()), true);
        return 1;
    }

    /** {@code playerdata clear [player]} — start over; one copy stays on disk for undoing a mistake. */
    private static int playerDataClear(CommandContext<CommandSourceStack> ctx, ServerPlayer target) {
        var subject = resolvePlayer(ctx, target);
        if (subject == null) return 0;
        var service = mod(ctx).getApplicationService();
        var actorUuid = ctx.getSource().getEntity() instanceof ServerPlayer actor ? actor.getUUID() : null;
        var result = service.adminClearPlayerData(
                new com.storynpcs.service.PlayerProgressionActionRequest(
                        "playerdata.clear",
                        actorUuid != null && actorUuid.equals(subject.getUUID()) ? "player" : "command",
                        actorUuid, subject.getUUID(), UUID.randomUUID(),
                        Right.PLAYERS.has(ctx.getSource()) ? 2 : 0));
        if (!result.applied()) {
            String reason = result.decision() != null ? result.decision().message() : "clear denied";
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.text", reason));
            return 0;
        }
        var mod = mod(ctx);
        if (mod != null) {
            mod.getEventPublisher().publish(new com.storynpcs.api.event.RemoteAdminAuditEvent(
                    "playerdata.clear", actorUuid, subject.getUUID().toString(), "record deleted"));
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.cleared_stored_data_for", subject.getScoreboardName()), true);
        var copy = mod.getProgressionRepository().clearedCopy(subject.getUUID());
        if (java.nio.file.Files.exists(copy)) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.cleared_data_copy",
                    copy.normalize().toString(), subject.getUUID() + ".json"), false);
        }
        return 1;
    }

    /** {@code follower owner [npc_id]} — report loaded follower owners. */
    private static int followerOwnerReport(CommandContext<CommandSourceStack> ctx) {
        if (!(ctx.getSource().getEntity() instanceof ServerPlayer player)) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.only_players_can_inspect_followers"));
            return 0;
        }
        NamespacedId filter = null;
        try {
            filter = getNamespacedId(ctx, "npc_id");
        } catch (IllegalArgumentException notProvided) {
            // zero-arg form — report all loaded followers
        }
        var level = ctx.getSource().getLevel();
        var followers = new java.util.ArrayList<com.storynpcs.entity.StoryNpcEntity>();
        for (var entity : level.getEntitiesOfClass(com.storynpcs.entity.StoryNpcEntity.class,
                player.getBoundingBox().inflate(256.0))) {
            var role = entity.getFollowerRole();
            if (role == null) continue;
            if (filter != null && !filter.toString().equals(entity.getDefinitionId())) continue;
            if (!role.isOwnedBy(player.getUUID()) && !Right.PLAYERS.has(ctx.getSource())) continue;
            followers.add(entity);
        }
        if (followers.isEmpty()) {
            var scope = filter != null ? " for " + filter : "";
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.no_loaded_followers", scope), false);
            return 0;
        }
        for (var entity : followers) {
            var role = entity.getFollowerRole();
            var owner = role != null && role.getOwnerUuid() != null
                    ? role.getOwnerUuid().toString() : "<none>";
            var label = entity.getDefinitionId() + " @ " + entity.blockPosition().toShortString();
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.owner", label, owner), false);
        }
        return followers.size();
    }

    /** {@code follower owner <npc_id> <player>} — reassign ownership via canonical op. */
    private static int followerOwnerSet(CommandContext<CommandSourceStack> ctx, ServerPlayer newOwner) {
        if (!(ctx.getSource().getEntity() instanceof ServerPlayer player)) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.only_the_current_owner_can_reassign"));
            return 0;
        }
        var npcId = getNamespacedId(ctx, "npc_id");
        var level = ctx.getSource().getLevel();
        var service = mod(ctx).getApplicationService();
        int changed = 0;
        for (var entity : level.getEntitiesOfClass(com.storynpcs.entity.StoryNpcEntity.class,
                player.getBoundingBox().inflate(256.0))) {
            if (!npcId.toString().equals(entity.getDefinitionId())) continue;
            var role = entity.getFollowerRole();
            if (role == null || !role.isOwnedBy(player.getUUID())) continue;
            var request = com.storynpcs.service.FollowerStateMutationRequest.setOwner(
                    "player", player.getUUID(), player.getUUID(), npcId,
                    newOwner.getUUID(), java.util.UUID.randomUUID(),
                    Right.PLAYERS.has(ctx.getSource()) ? 2 : 0);
            var result = service.mutateFollowerState(request, role);
            if (result.applied()) changed++;
        }
        final int n = changed;
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.reassigned_follower_s_of_to", n, npcId, newOwner.getScoreboardName()), true);
        return n;
    }

    private static int setNpcDialogue(CommandContext<CommandSourceStack> ctx) {
        NamespacedId npcId = getNamespacedId(ctx, "npc_id");
        NamespacedId dialogueId = getNamespacedId(ctx, "dialogue_id");
        StoryNpcs mod = mod(ctx);
        try {
            var result = mutateNpc(ctx, mod.getApplicationService(), npcId,
                    npc -> npc.setDialogueId(dialogueId));
            if (result.hasErrors()) {
                ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.failed_to_assign_dialogue", result.formatReport(5)));
                return 0;
            }
            refreshLoadedEntities(ctx.getSource(), npcId);
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.assigned_dialogue_to_npc_persisted_to", dialogueId, npcId), true);
            return 1;
        } catch (NoSuchElementException e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.text", e.getMessage()));
            return 0;
        }
    }

    private static int setNpcFaction(CommandContext<CommandSourceStack> ctx) {
        NamespacedId npcId = getNamespacedId(ctx, "npc_id");
        NamespacedId factionId = getNamespacedId(ctx, "faction_id");
        StoryNpcs mod = mod(ctx);
        try {
            var result = mutateNpc(ctx, mod.getApplicationService(), npcId,
                    npc -> npc.setFactionId(factionId));
            if (result.hasErrors()) {
                ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.failed_to_assign_faction", result.formatReport(5)));
                return 0;
            }
            refreshLoadedEntities(ctx.getSource(), npcId);
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.assigned_faction_to_npc_persisted_to", factionId, npcId), true);
            return 1;
        } catch (NoSuchElementException e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.text", e.getMessage()));
            return 0;
        }
    }

    private static int setNpcVariant(CommandContext<CommandSourceStack> ctx) {
        NamespacedId npcId = getNamespacedId(ctx, "npc_id");
        String raw = StringArgumentType.getString(ctx, "type");
        StoryNpcs mod = mod(ctx);
        com.storynpcs.domain.npc.NpcVariant variant;
        try {
            variant = com.storynpcs.domain.npc.NpcVariant.fromWire(raw);
        } catch (IllegalArgumentException e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.text", e.getMessage()));
            return 0;
        }
        var result = mutateNpc(ctx, mod.getApplicationService(), npcId,
                def -> {
                    def.getDisplay().becomeMob("");
                    def.getDisplay().setVariant(variant);
                });
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        refreshLoadedEntities(ctx.getSource(), npcId);
        com.storynpcs.domain.npc.NpcVariant chosen = variant;
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.set_variant_of_to_persisted_to", npcId, chosen.wire()), true);
        return 1;
    }

    /** Gives an NPC the body of a mob, or with "" a human one. */
    private static int setNpcMob(CommandContext<CommandSourceStack> ctx, String mob) {
        NamespacedId npcId = getNamespacedId(ctx, "npc_id");
        if (!mob.isEmpty() && com.storynpcs.entity.MobBody.type(mob).isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.no_such_mob", mob));
            return 0;
        }
        var result = mutateNpc(ctx, mod(ctx).getApplicationService(), npcId, def -> def.getDisplay().becomeMob(mob));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        refreshLoadedEntities(ctx.getSource(), npcId);
        Component look = mob.isEmpty() ? Component.translatable("command.storynpcs.human")
                : com.storynpcs.entity.MobBody.type(mob).orElseThrow().getDescription();
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.npc_looks_like", npcId, look), true);
        return 1;
    }

    private static int setNpcPart(CommandContext<CommandSourceStack> ctx) {
        NamespacedId npcId = getNamespacedId(ctx, "npc_id");
        StoryNpcs mod = mod(ctx);
        com.storynpcs.domain.npc.NpcCosmeticPart spec;
        try {
            var part = com.storynpcs.domain.npc.NpcBodyPart.fromWire(
                    StringArgumentType.getString(ctx, "part"));
            int type = IntegerArgumentType.getInteger(ctx, "type");
            String colorRaw = StringArgumentType.getString(ctx, "color")
                    .replaceFirst("^#", "");
            int color = Integer.parseInt(colorRaw, 16);
            var behavior = com.storynpcs.domain.npc.NpcCosmeticPart.PartBehavior.fromWire(
                    StringArgumentType.getString(ctx, "behavior"));
            spec = new com.storynpcs.domain.npc.NpcCosmeticPart(part, type, color, behavior);
        } catch (IllegalArgumentException e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.text", e.getMessage()));
            return 0;
        }
        var result = mutateNpc(ctx, mod.getApplicationService(), npcId,
                def -> def.getDisplay().setPart(spec));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        refreshLoadedEntities(ctx.getSource(), npcId);
        com.storynpcs.domain.npc.NpcCosmeticPart applied = spec;
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.set_part_of_type_persisted_to",
                    applied.part().wire(), npcId, applied.type(), String.format("%06X", applied.color()), applied.behavior().wire()), true);
        return 1;
    }

    private static int clearNpcPart(CommandContext<CommandSourceStack> ctx) {
        NamespacedId npcId = getNamespacedId(ctx, "npc_id");
        String raw = StringArgumentType.getString(ctx, "part");
        StoryNpcs mod = mod(ctx);
        var result = "clear".equalsIgnoreCase(raw)
                ? mutateNpc(ctx, mod.getApplicationService(), npcId,
                        def -> def.getDisplay().setParts(java.util.Map.of()))
                : mutateNpc(ctx, mod.getApplicationService(), npcId,
                        def -> def.getDisplay().clearPart(
                                com.storynpcs.domain.npc.NpcBodyPart.fromWire(raw)));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        refreshLoadedEntities(ctx.getSource(), npcId);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.cleared_of_persisted_to_yaml",
                    ("clear".equalsIgnoreCase(raw) ? "all parts" : "part '" + raw + "'"), npcId), true);
        return 1;
    }

    /** Runtime emote trigger — applies to every live projection of the definition. */
    private static int playNpcEmote(CommandContext<CommandSourceStack> ctx) {
        NamespacedId npcId = getNamespacedId(ctx, "npc_id");
        String raw = StringArgumentType.getString(ctx, "type");
        int duration = com.storynpcs.domain.npc.NpcEmote.DEFAULT_DURATION_TICKS;
        for (var node : ctx.getNodes()) {
            if ("duration".equals(node.getNode().getName())) {
                duration = IntegerArgumentType.getInteger(ctx, "duration");
                break;
            }
        }
        com.storynpcs.domain.npc.NpcEmote emote;
        try {
            emote = com.storynpcs.domain.npc.NpcEmote.fromWire(raw);
        } catch (IllegalArgumentException e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.text", e.getMessage()));
            return 0;
        }
        CommandSourceStack source = ctx.getSource();
        int affected = 0;
        for (ServerLevel level : source.getServer().getAllLevels()) {
            for (net.minecraft.world.entity.Entity entity : level.getAllEntities()) {
                if (entity instanceof StoryNpcEntity npc
                        && npcId.toString().equals(npc.getDefinitionId())) {
                    npc.playEmote(emote, duration);
                    affected++;
                }
            }
        }
        if (affected == 0) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.no_live_entities_of_spawn_one", npcId));
            return 0;
        }
        int count = affected;
        com.storynpcs.domain.npc.NpcEmote chosen = emote;
        source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.emote_playing_on_entit_ies_of", chosen.wire(), count, npcId), true);
        return 1;
    }

    private static int spawnNpc(CommandContext<CommandSourceStack> ctx, Vec3 pos) {
        CommandSourceStack source = ctx.getSource();
        NamespacedId id = getNamespacedId(ctx, "npc_id");

        DefinitionRegistry reg = mod(ctx).getRegistry();
        if (reg.getNpc(id).isEmpty()) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.npc_definition_not_found", id));
            return 0;
        }

        Vec3 spawnPos = pos;
        if (spawnPos == null) {
            if (source.getEntity() instanceof ServerPlayer player
                    && player.level() == source.getLevel()
                    && player.position().equals(source.getPosition())) {
                spawnPos = spotInFrontOf(player);
            } else if (source.getEntity() != null) {
                spawnPos = source.getPosition(); // "execute positioned" names the spot itself
            } else {
                source.sendFailure(Component.translatable("command.storynpcs.position_must_be_specified_when_executed"));
                return 0;
            }
        }

        ServerLevel level = source.getLevel();
        com.storynpcs.entity.StoryNpcEntity entity = com.storynpcs.entity.StoryNpcRegistry.STORY_NPC.get().create(level);
        if (entity == null) {
            source.sendFailure(Component.translatable("command.storynpcs.failed_to_create_npc_entity"));
            return 0;
        }

        entity.setPos(spawnPos.x, spawnPos.y, spawnPos.z);
        if (pos == null && source.getEntity() instanceof ServerPlayer player) {
            turnTowards(entity, player);
        }
        entity.setDefinitionId(id.toString());
        entity.setStartPosition(entity.blockPosition());
        level.addFreshEntity(entity);

        final Vec3 finalPos = spawnPos;
        source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.spawned_at",
                    id, String.format("%.1f", finalPos.x), String.format("%.1f", finalPos.y), String.format("%.1f", finalPos.z)), true);
        return 1;
    }

    /**
     * Spawns an owner-bound fake-living display puppet (#148). The puppet
     * renders as the chosen entity type, is bound to the executing player's
     * session, and self-discards once that owner is gone.
     */
    private static int spawnFakeLiving(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.translatable("command.storynpcs.a_fake_living_puppet_must_be"));
            return 0;
        }
        ResourceLocation typeId = ResourceLocationArgument.getId(ctx, "entity_type");
        var typeOpt = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(typeId);
        if (typeOpt.isEmpty()) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.unknown_entity_type", typeId));
            return 0;
        }
        ServerLevel level = source.getLevel();
        // A "fake living" must render as a living entity — probe the type so
        // markers/players/other non-living types can't leave invisible,
        // invulnerable, persistent ghosts behind.
        var probe = typeOpt.get().create(level);
        if (!(probe instanceof net.minecraft.world.entity.LivingEntity)) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.is_not_a_living_entity_type", typeId));
            return 0;
        }
        var fake = new com.storynpcs.entity.FakeLivingEntity(
                com.storynpcs.entity.StoryNpcRegistry.NPC_FAKE_LIVING.get(), level);
        fake.setPos(player.getX() + 1.0, player.getY(), player.getZ() + 1.0);
        fake.setOwnerUuid(player.getUUID());
        fake.setDisplayEntityType(typeOpt.get());
        level.addFreshEntity(fake);
        source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.spawned_fake_living_displaying_owner_bound", typeId), true);
        return 1;
    }

    private static int deleteNpc(CommandContext<CommandSourceStack> ctx) {
        NamespacedId id = getNamespacedId(ctx, "npc_id");
        StoryNpcs mod = mod(ctx);
        var result = mod.getApplicationService().deleteNpc(
                commandMutationRequest(ctx, mod.getApplicationService(), "npc", "delete", id));
        if (result.applied()) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.deleted_npc_definition_from_registry_to", id, id), true);
            return 1;
        } else {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_deletion_rejected", result.diagnostics().formatReport(3)));
            return 0;
        }
    }

    /**
     * One command to a working NPC: scaffold a valid YAML definition, validate + persist
     * it through the application service, then spawn it at the admin's feet in-game.
     * From the console the entity step is skipped and a clickable [Spawn] is offered.
     */
    private static int createNpc(CommandContext<CommandSourceStack> ctx, String name) {
        CommandSourceStack source = ctx.getSource();
        NamespacedId id = getNamespacedId(ctx, "npc_id");
        StoryNpcs mod = mod(ctx);
        if (mod.getRegistry().getNpc(id).isPresent()) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.npc_already_exists_use_storynpcs_npc", id, id));
            return 0;
        }

        String displayName = (name != null && !name.isBlank()) ? name.trim() : humanizeName(id.getPath());
        var def = new com.storynpcs.domain.npc.NpcDefinition(id, displayName);
        var result = mod.getApplicationService().createNpc(
                commandMutationRequest(ctx, mod.getApplicationService(), "npc", "create", id), def);
        if (!result.applied()) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.npc_scaffold_rejected_nothing_written", result.formatReport(10)));
            return 0;
        }

        final String fileName = com.storynpcs.yaml.YamlDefinitionWriter.fileNameFor(id);
        // In-game: spawn it in front of the admin — zero extra steps to a working NPC
        if (source.getEntity() != null) {
            source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.created_npc_saved_to_npcs_yaml", displayName, id, fileName), true);
            return spawnNpc(ctx, null);
        }
        // Console: definition exists but no position — offer the one-click spawn path
        MutableComponent line = Component.translatableEscape("command.storynpcs.created_npc_saved_to_npcs_yaml_2", displayName, id, fileName)
                .append(clickable("§a[Spawn]", "/storynpcs npc spawn " + id + " ",
                        ClickEvent.Action.SUGGEST_COMMAND, "Spawn '" + id + "' (add coordinates)"))
                .append(Component.literal(" "))
                .append(clickable("§b[Info]", "/storynpcs npc info " + id,
                        ClickEvent.Action.RUN_COMMAND, "View '" + id + "' details"));
        source.sendSuccess(() -> line, true);
        return 1;
    }

    /** "guard_captain" → "Guard Captain" — sensible display name when none is given. */
    private static String humanizeName(String path) {
        String[] parts = path.split("[^a-zA-Z0-9]+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0)));
            if (p.length() > 1) sb.append(p.substring(1));
        }
        return sb.length() > 0 ? sb.toString() : path;
    }

    // ---------------------------------------------------------------------------
    // /storynpcs quickstart — zero-reading on-ramp: one demo NPC + all five wands.
    // ---------------------------------------------------------------------------

    /** Bundled starter NPC — preferred demo target when it has a working dialogue. */
    private static final NamespacedId QUICKSTART_SEEDED_NPC = NamespacedId.of("storynpcs:guard_captain");
    /** Throwaway NPC scaffolded when the bundled starter content is absent. */
    static final NamespacedId QUICKSTART_DEMO_NPC = NamespacedId.of("storynpcs:quickstart_demo");
    static final NamespacedId QUICKSTART_DEMO_DIALOGUE = NamespacedId.of("storynpcs:quickstart_dialogue");
    /** Reuse radius in blocks — a prior quickstart NPC within range is reused, never duplicated. */
    static final double QUICKSTART_REUSE_RADIUS = 32.0;
    /** Spawn distance in front of the sender. */
    private static final double QUICKSTART_SPAWN_OFFSET = 2.5;

    /**
     * Picks the NPC definition the demo should use, or {@code null} when neither the
     * seeded captain nor an already-scaffolded demo NPC is usable and scaffolding
     * is required.
     */
    static NamespacedId resolveDemoNpcId(DefinitionRegistry reg) {
        if (isTalkableDemo(reg, QUICKSTART_SEEDED_NPC)) return QUICKSTART_SEEDED_NPC;
        if (isTalkableDemo(reg, QUICKSTART_DEMO_NPC)) return QUICKSTART_DEMO_NPC;
        return null;
    }

    private static boolean isTalkableDemo(DefinitionRegistry reg, NamespacedId id) {
        return reg.getNpc(id)
                .filter(n -> n.getDialogueId() != null && reg.getDialogue(n.getDialogueId()).isPresent())
                .isPresent();
    }

    /** Marks the demo cast, so it can be removed again with one command. */
    static final String QUICKSTART_TAG = "storynpcs_quickstart";
    private static final List<NamespacedId> QUICKSTART_CAST = List.of(QUICKSTART_SEEDED_NPC,
            NamespacedId.of("storynpcs:merchant"), NamespacedId.of("storynpcs:mercenary"));
    private static final NamespacedId QUICKSTART_ENEMY = NamespacedId.of("storynpcs:goblin_raider");
    private static final int QUICKSTART_ENEMIES = 3;
    private static final double QUICKSTART_ENEMY_DISTANCE = 24.0;
    /** How far from its place in the row an NPC may end up when the ground there is uneven. */
    private static final int QUICKSTART_CAST_SEARCH = 6;
    private static final int QUICKSTART_ENEMY_SEARCH = 10;
    private static final int QUICKSTART_CAST_HEIGHT = 4;

    private static int quickstart(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        ServerPlayer player;
        try {
            player = source.getPlayerOrException();
        } catch (CommandSyntaxException e) {
            source.sendFailure(Component.translatable("command.storynpcs.quickstart.player_only"));
            return 0;
        }
        StoryNpcs mod = mod(ctx);
        DefinitionRegistry reg = mod.getRegistry();

        // 1. Definitions come from the bundled YAML only. A world that already had
        // its own content gets the missing starter files added next to it.
        if (QUICKSTART_CAST.stream().anyMatch(id -> !isTalkableDemo(reg, id))
                || reg.getNpc(QUICKSTART_ENEMY).isEmpty() || reg.getAllChecks().isEmpty()) {
            Path definitionsDir = definitionsDir(source.getServer());
            if (mod.getLifecycleHandler().installMissingStarterDefinitions(definitionsDir) > 0) {
                try {
                    reloadDefinitions(source.getServer(), mod);
                } catch (Exception e) {
                    StoryNpcs.LOGGER.error("Could not load the quickstart definitions", e);
                }
            }
        }
        NamespacedId demoId = resolveDemoNpcId(reg);
        if (demoId == null) {
            source.sendFailure(Component.translatable("command.storynpcs.quickstart.no_definitions"));
            return 0;
        }

        // 2. The cast stands in a row facing the player, with goblins further out.
        // NPCs already nearby are reused, never duplicated.
        Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
        Vec3 side = new Vec3(-look.z, 0.0, look.x);
        List<NamespacedId> cast = demoId.equals(QUICKSTART_SEEDED_NPC) ? QUICKSTART_CAST : List.of(demoId);
        int spawned = 0;
        int noRoom = 0;
        for (int i = 0; i < cast.size(); i++) {
            if (!isTalkableDemo(reg, cast.get(i)) || isNearby(player, cast.get(i))) continue;
            double offset = (i - (cast.size() - 1) / 2.0) * 2.5;
            Vec3 at = player.position().add(look.scale(QUICKSTART_SPAWN_OFFSET + 1.5)).add(side.scale(offset));
            Vec3 ground = findOpenSpot(player, at, QUICKSTART_CAST_SEARCH, true);
            if (ground != null && spawnDemoNpc(player, cast.get(i), ground)) spawned++;
            else noRoom++;
        }
        if (noRoom > 0) {
            source.sendFailure(Component.translatable("command.storynpcs.quickstart.no_room", noRoom));
            if (!isNearby(player, demoId)) return 0;
        }
        boolean enemies = isNearby(player, QUICKSTART_ENEMY);
        if (!enemies && reg.getNpc(QUICKSTART_ENEMY).isPresent()) {
            for (int i = 0; i < QUICKSTART_ENEMIES; i++) {
                Vec3 ground = findOpenSpot(player, player.position()
                        .add(look.scale(QUICKSTART_ENEMY_DISTANCE + (i % 2) * 2.0)).add(side.scale((i - 1) * 3.0)),
                        QUICKSTART_ENEMY_SEARCH, false);
                enemies |= ground != null && spawnDemoNpc(player, QUICKSTART_ENEMY, ground);
            }
        }

        // 3. One of each wand, skipping what the sender already carries (offhand included)
        for (var wand : List.of(StoryNpcsItems.NPC_WAND, StoryNpcsItems.NPC_DIALOGUE_WAND, StoryNpcsItems.NPC_PATH,
                StoryNpcsItems.NPC_CLONER, StoryNpcsItems.NPC_REMOVER)) {
            if (player.getInventory().hasAnyMatching(s -> s.is(wand.get()))) continue;
            ItemStack stack = new ItemStack(wand.get());
            if (!player.getInventory().add(stack)) player.drop(stack, false);
        }

        // 4. What to try first, for the sender only
        String npcName = reg.getNpc(demoId).map(n -> n.getDisplay().getName()).orElse(demoId.toString());
        source.sendSuccess(() -> Component.translatable("command.storynpcs.quickstart.ready")
                .withStyle(ChatFormatting.GOLD), false);
        String talk = enemies ? "command.storynpcs.quickstart.bounty" : "command.storynpcs.quickstart.talk";
        source.sendSuccess(() -> guideLine(1, talk, npcName), false);
        if (cast.size() > 1) {
            source.sendSuccess(() -> guideLine(2, "command.storynpcs.quickstart.services"), false);
        }
        source.sendSuccess(() -> guideLine(cast.size() > 1 ? 3 : 2, "command.storynpcs.quickstart.edit",
                StoryNpcsItems.NPC_DIALOGUE_WAND.get().getDescription(),
                StoryNpcsItems.NPC_WAND.get().getDescription()), false);
        source.sendSuccess(() -> clickable("", "/storynpcs quickstart remove", ClickEvent.Action.RUN_COMMAND,
                "/storynpcs quickstart remove").append(Component.translatable("command.storynpcs.quickstart.cleanup"))
                .withStyle(ChatFormatting.GRAY), false);
        return Math.max(1, spawned);
    }

    private static Component guideLine(int step, String key, Object... args) {
        return Component.literal(" " + step + ". ").withStyle(ChatFormatting.YELLOW)
                .append(Component.translatable(key, args).withStyle(ChatFormatting.WHITE));
    }

    private static boolean isNearby(ServerPlayer player, NamespacedId id) {
        return !player.serverLevel().getEntitiesOfClass(StoryNpcEntity.class,
                player.getBoundingBox().inflate(QUICKSTART_REUSE_RADIUS),
                e -> id.toString().equals(e.getDefinitionId())).isEmpty();
    }

    private static boolean spawnDemoNpc(ServerPlayer player, NamespacedId id, Vec3 pos) {
        StoryNpcEntity entity = com.storynpcs.entity.StoryNpcRegistry.STORY_NPC.get().create(player.serverLevel());
        if (entity == null) return false;
        entity.setPos(pos.x, pos.y, pos.z);
        turnTowards(entity, player);
        entity.setDefinitionId(id.toString());
        entity.setStartPosition(entity.blockPosition());
        entity.addTag(QUICKSTART_TAG);
        return player.serverLevel().addFreshEntity(entity);
    }

    private static void turnTowards(StoryNpcEntity entity, ServerPlayer player) {
        float yaw = (float) Math.toDegrees(Math.atan2(player.getZ() - entity.getZ(), player.getX() - entity.getX())) - 90.0F;
        entity.setYRot(yaw);
        entity.setYHeadRot(yaw);
        entity.setYBodyRot(yaw);
    }

    /**
     * Two blocks in front of the player, on the ground there. In mid-air the spot stays
     * level with the player. With a wall in the way, it is the player's own position.
     */
    private static Vec3 spotInFrontOf(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 ahead = player.position().add(Vec3.directionFromRotation(0.0F, player.getYRot()).scale(2.0));
        Vec3 ground = findStandingRoom(level, ahead);
        for (Vec3 spot : ground != null ? List.of(ground, ahead) : List.of(ahead)) {
            var body = com.storynpcs.entity.StoryNpcRegistry.STORY_NPC.get().getDimensions().makeBoundingBox(spot);
            if (level.noCollision(body) && canSee(player, spot)) {
                return spot;
            }
        }
        return player.position();
    }

    /**
     * The open spot closest to {@code wanted}: room to stand, and nobody there yet, the player
     * included. With {@code besidePlayer} it is also near the player's height, and a spot the
     * player can see wins over a hidden one. Null when there is none within {@code radius}.
     */
    private static Vec3 findOpenSpot(ServerPlayer player, Vec3 wanted, int radius, boolean besidePlayer) {
        ServerLevel level = player.serverLevel();
        var offsets = new java.util.ArrayList<net.minecraft.core.BlockPos>();
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) offsets.add(new net.minecraft.core.BlockPos(x, 0, z));
        }
        offsets.sort(java.util.Comparator.comparingInt(o -> o.getX() * o.getX() + o.getZ() * o.getZ()));
        var size = com.storynpcs.entity.StoryNpcRegistry.STORY_NPC.get().getDimensions();
        Vec3 hidden = null;
        for (var offset : offsets) {
            Vec3 spot = findStandingRoom(level, wanted.add(offset.getX(), 0.0, offset.getZ()));
            if (spot == null) continue;
            if (besidePlayer && Math.abs(spot.y - player.getY()) > QUICKSTART_CAST_HEIGHT) continue;
            var body = size.makeBoundingBox(spot);
            if (!level.noCollision(body) || !level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                    body.inflate(0.6, 0.0, 0.6)).isEmpty()) continue;
            if (!besidePlayer || canSee(player, spot)) return spot;
            if (hidden == null) hidden = spot;
        }
        return hidden;
    }

    private static boolean canSee(ServerPlayer player, Vec3 spot) {
        return player.serverLevel().clip(new net.minecraft.world.level.ClipContext(player.getEyePosition(),
                spot.add(0.0, 1.5, 0.0), net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, player))
                .getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    /** The closest height where an NPC fits: solid ground below two free blocks. */
    private static Vec3 findStandingRoom(ServerLevel level, Vec3 near) {
        var column = net.minecraft.core.BlockPos.containing(near);
        for (int step = 0; step <= 16; step++) {
            // 0, 1, -1, 2, -2, ...
            var pos = column.above((step + 1) / 2 * (step % 2 == 0 ? -1 : 1));
            if (level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP)
                    && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                    && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                    && level.getFluidState(pos).isEmpty()) {
                return Vec3.atBottomCenterOf(pos);
            }
        }
        return null;
    }

    /** Removes the demo NPCs in loaded chunks. Their definitions stay available. */
    private static int removeQuickstart(CommandContext<CommandSourceStack> ctx) {
        int removed = 0;
        for (ServerLevel level : ctx.getSource().getServer().getAllLevels()) {
            for (var entity : com.google.common.collect.Lists.newArrayList(level.getAllEntities())) {
                if (entity instanceof StoryNpcEntity && entity.getTags().contains(QUICKSTART_TAG)) {
                    entity.discard();
                    removed++;
                }
            }
        }
        int count = removed;
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "command.storynpcs.quickstart.removed", count), true);
        return removed;
    }

    // Dialogue Handlers
    private static int listDialogues(CommandContext<CommandSourceStack> ctx) {
        DefinitionRegistry reg = mod(ctx).getRegistry();
        Collection<DialogueGraph> dialogues = reg.getAllDialogues();
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.dialogues_loaded", dialogues.size()), false);
        for (DialogueGraph d : dialogues) {
            MutableComponent line = clickable(
                    String.format(" - %s: '%s' (Entry: %s, Nodes: %d)",
                            d.getId(), d.getTitle(), d.getEntryNodeId(), d.getNodes().size()),
                    "/storynpcs dialogue info " + d.getId(), ClickEvent.Action.RUN_COMMAND,
                    "Click to view " + d.getId() + " details and actions");
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return dialogues.size();
    }

    private static int infoDialogue(CommandContext<CommandSourceStack> ctx) {
        NamespacedId id = getNamespacedId(ctx, "dialogue_id");
        DefinitionRegistry reg = mod(ctx).getRegistry();
        var dOpt = reg.getDialogue(id);
        if (dOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.dialogue_not_found", id));
            return 0;
        }
        DialogueGraph d = dOpt.get();
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.dialogue", d.getId(), d.getTitle()), false);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.entry_node", d.getEntryNodeId()), false);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.total_nodes", d.getNodes().size()), false);
        var referencingNpcs = mod(ctx).getApplicationService().findNpcsReferencingDialogue(id);
        if (!referencingNpcs.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.referenced_by_npcs", referencingNpcs), false);
        }
        if (Right.DIALOGUES.has(ctx.getSource())) {
            MutableComponent actions = Component.literal(" §7[ ")
                    .append(clickable("§bOpen Editor", "/storynpcs dialogue edit " + id,
                            ClickEvent.Action.RUN_COMMAND, "Open the visual editor for '" + id + "'"))
                    .append(Component.literal(" §7| "))
                    .append(clickable("§aStart", "/storynpcs dialogue start " + id + " ",
                            ClickEvent.Action.SUGGEST_COMMAND, "Start dialogue '" + id + "' (pick a player)"))
                    .append(Component.literal(" §7| "))
                    .append(clickable("§cDelete", "/storynpcs dialogue delete " + id,
                            ClickEvent.Action.SUGGEST_COMMAND, "Delete '" + id + "' definition (confirm with Enter)"))
                    .append(Component.literal(" §7]"));
            ctx.getSource().sendSuccess(() -> actions, false);
        }
        return 1;
    }

    private static int createDialogue(CommandContext<CommandSourceStack> ctx, String title) {
        CommandSourceStack source = ctx.getSource();
        NamespacedId id = getNamespacedId(ctx, "dialogue_id");
        StoryNpcs mod = mod(ctx);
        if (mod.getRegistry().getDialogue(id).isPresent()) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.dialogue_already_exists_use_storynpcs_dialogue", id, id));
            return 0;
        }

        String dialogueTitle = (title != null && !title.isBlank()) ? title.trim() : humanizeName(id.getPath());
        var result = mod.getApplicationService().createDialogue(
                commandMutationRequest(ctx, mod.getApplicationService(), "dialogue", "create", id), dialogueTitle);
        if (!result.applied()) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.dialogue_scaffold_rejected", result.formatReport(10)));
            return 0;
        }

        final String fileName = com.storynpcs.yaml.YamlDefinitionWriter.fileNameFor(id);
        if (source.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
            // In-game: open the visual editor right away for the new dialogue!
            var dialogueOpt = mod.getRegistry().getDialogue(id);
            if (dialogueOpt.isPresent()) {
                com.storynpcs.network.EditorOpener.openDialogue(player, mod, dialogueOpt.get());
            }
            source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.created_dialogue_saved_to_dialogues_yaml", dialogueTitle, id, fileName), true);
            return 1;
        }

        // Console:
        MutableComponent line = Component.translatableEscape("command.storynpcs.created_dialogue_saved_to_dialogues_yaml_2", dialogueTitle, id, fileName)
                .append(clickable("§b[Info]", "/storynpcs dialogue info " + id,
                        ClickEvent.Action.RUN_COMMAND, "View '" + id + "' details"));
        source.sendSuccess(() -> line, true);
        return 1;
    }

    private static int deleteDialogue(CommandContext<CommandSourceStack> ctx) {
        NamespacedId id = getNamespacedId(ctx, "dialogue_id");
        StoryNpcs mod = mod(ctx);
        // #233: deleting a dialogue an NPC still uses left a dangling reference that then
        // blocked every save in the world. Refuse instead, and say how to unblock it.
        var referencingNpcs = mod.getApplicationService().findNpcsReferencingDialogue(id);
        if (!referencingNpcs.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.dialogue_is_still_referenced_by_npc", id, referencingNpcs));
            return 0;
        }
        var result = mod.getApplicationService().deleteUnreferencedDialogue(
                commandMutationRequest(ctx, mod.getApplicationService(), "dialogue", "delete", id));
        if (result.applied()) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.deleted_dialogue_definition_from_registry_and", id), true);
            return 1;
        } else {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.dialogue_deletion_rejected", result.diagnostics().formatReport(3)));
            return 0;
        }
    }

    private static int startDialogue(CommandContext<CommandSourceStack> ctx, ServerPlayer targetPlayer) {
        ServerPlayer player = targetPlayer;
        if (player == null) {
            if (ctx.getSource().getEntity() instanceof ServerPlayer sp) {
                player = sp;
            } else {
                ctx.getSource().sendFailure(Component.translatable("command.storynpcs.player_must_be_specified_when_executed"));
                return 0;
            }
        }
        NamespacedId id = getNamespacedId(ctx, "dialogue_id");
        try {
            DialogueView view = mod(ctx).getApplicationService().startDialogue(
                    player.getUUID(), id, null,
                    player.level().dimension().location().toString(),
                    player.getX(), player.getY(), player.getZ()
            );
            StoryNpcsNetwork.sendOpenDialogue(player, view);
            ServerPlayer finalPlayer = player;
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.started_dialogue_for", id, finalPlayer.getScoreboardName()), true);
            return 1;
        } catch (Exception e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.failed_to_start_dialogue", e.getMessage()));
            return 0;
        }
    }

    // Quest Handlers
    private static int editDialogue(CommandContext<CommandSourceStack> ctx) {
        NamespacedId id = getNamespacedId(ctx, "dialogue_id");
        StoryNpcs mod = mod(ctx);
        var dialogueOpt = mod.getRegistry().getDialogue(id);
        if (dialogueOpt.isEmpty()) {
            MutableComponent failMsg = Component.translatableEscape("command.storynpcs.dialogue_not_found_2", id)
                    .append(clickable("§a[Create & Edit]", "/storynpcs dialogue create " + id,
                            ClickEvent.Action.RUN_COMMAND, "Scaffold '" + id + "' and open visual editor immediately"));
            ctx.getSource().sendFailure(failMsg);
            return 0;
        }
        if (!(ctx.getSource().getEntity() instanceof net.minecraft.server.level.ServerPlayer player)) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.the_dialogue_editor_can_only_be"));
            return 0;
        }
        // VULN-49: send the editor-open packet so the client actually opens DialogueEditorScreen.
        // The full graph travels with the packet — the client has no definition registry
        // on a dedicated server, so sending only the id would open an empty editor.
        com.storynpcs.network.EditorOpener.openDialogue(player, mod, dialogueOpt.get());
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.opening_visual_dialogue_editor_for", id), false);
        return 1;
    }

    private static int listQuests(CommandContext<CommandSourceStack> ctx) {
        DefinitionRegistry reg = mod(ctx).getRegistry();
        Collection<Quest> quests = reg.getAllQuests();
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.quests_loaded", quests.size()), false);
        for (Quest q : quests) {
            MutableComponent line = clickable(
                    String.format(" - %s: '%s' (%s, Objectives: %d)",
                            q.getId(), q.getTitle(), q.getCategory(), q.getObjectives().size()),
                    "/storynpcs quest info " + q.getId(), ClickEvent.Action.RUN_COMMAND,
                    "Click to view quest " + q.getId() + " details and actions");
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return quests.size();
    }

    /** The kind of another mod says more than the type CUSTOM. */
    private static String kindOr(String customType, Enum<?> type) {
        return customType == null || customType.isBlank() ? type.name() : customType;
    }

    private static int infoQuest(CommandContext<CommandSourceStack> ctx) {
        NamespacedId id = getNamespacedId(ctx, "quest_id");
        DefinitionRegistry reg = mod(ctx).getRegistry();
        var qOpt = reg.getQuest(id);
        if (qOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.quest_not_found", id));
            return 0;
        }
        Quest q = qOpt.get();
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.quest", q.getId(), q.getTitle()), false);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.category_repeat", q.getCategory(), q.getRepeatType()), false);
        if (q.getTimeLimitSeconds() > 0) {
            ctx.getSource().sendSuccess(() -> Component.translatable("command.storynpcs.quest.info.time_limit",
                    QuestTime.text(q.getTimeLimitSeconds())), false);
        }
        if (q.getPrerequisites() != null && !q.getPrerequisites().isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.prerequisites", q.getPrerequisites()), false);
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.objectives", q.getObjectives().size()), false);
        for (var obj : q.getObjectives()) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.target_required",
                    kindOr(obj.getCustomType(), obj.getType()), obj.getId(), obj.getTarget(), obj.getRequiredCount())
                    .append(obj.getRegion().isBlank() ? Component.empty()
                            : Component.translatableEscape("command.storynpcs.quest.info.region", obj.getRegion()))
                    .append(obj.getDestination().isBlank() ? Component.empty()
                            : Component.translatableEscape("command.storynpcs.quest.info.destination", obj.getDestination()))
                    .append(obj.getEnemies().isEmpty() ? Component.empty()
                            : Component.translatableEscape("command.storynpcs.quest.info.enemies", obj.getEnemyCount(),
                                    String.join(", ", obj.getEnemies()))), false);
        }
        if (q.getRewards() != null && !q.getRewards().isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.rewards", q.getRewards().size()), false);
            for (var rew : q.getRewards()) {
                ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.amount",
                    kindOr(rew.getCustomType(), rew.getType()), rew.getTarget(), rew.getAmount())
                    .append(rew.getChance() == QuestReward.ALWAYS ? Component.empty()
                            : Component.translatable("command.storynpcs.quest.info.chance", rew.getChance()))
                    .append(rew.isPick() ? Component.translatable("command.storynpcs.quest.info.pick") : Component.empty()), false);
            }
        }
        if (Right.QUESTS.has(ctx.getSource())) {
            MutableComponent actions = Component.literal(" §7[ ")
                    .append(clickable("§aStart Quest", "/storynpcs quest start " + id + " ",
                            ClickEvent.Action.SUGGEST_COMMAND, "Start quest '" + id + "' (pick a player)"))
                    .append(Component.literal(" §7| "))
                    .append(clickable("§eComplete Quest", "/storynpcs quest complete " + id + " ",
                            ClickEvent.Action.SUGGEST_COMMAND, "Force-complete quest '" + id + "' (pick a player)"))
                    .append(Component.literal(" §7]"));
            ctx.getSource().sendSuccess(() -> actions, false);
        }
        return 1;
    }

    private static int startQuest(CommandContext<CommandSourceStack> ctx, ServerPlayer targetPlayer) {
        ServerPlayer player = targetPlayer;
        if (player == null) {
            if (ctx.getSource().getEntity() instanceof ServerPlayer sp) {
                player = sp;
            } else {
                ctx.getSource().sendFailure(Component.translatable("command.storynpcs.player_must_be_specified_when_executed"));
                return 0;
            }
        }
        NamespacedId id = getNamespacedId(ctx, "quest_id");
        try {
            var service = mod(ctx).getApplicationService();
            UUID actorUuid = ctx.getSource().getEntity() instanceof ServerPlayer actor
                    ? actor.getUUID() : null;
            var request = new com.storynpcs.service.QuestProgressionMutationRequest(
                    "command", actorUuid, player.getUUID(), id,
                    com.storynpcs.service.QuestProgressionMutationRequest.Action.START,
                    "", 0, service.currentQuestProgressionRevision(player.getUUID()), UUID.randomUUID(),
                    Right.PLAYERS.has(ctx.getSource()) ? 2 : 0);
            var result = service.mutateQuestProgression(request);
            if (result.hasErrors()) {
                ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.failed_to_start_quest", result.formatReport()));
                return 0;
            }
            if (!result.applied()) {
                ctx.getSource().sendFailure(Component.literal(result.formatReport()));
                return 0;
            }
            ServerPlayer finalPlayer = player;
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.started_quest_for", id, finalPlayer.getScoreboardName()), true);
            return 1;
        } catch (Exception e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.failed_to_start_quest", e.getMessage()));
            return 0;
        }
    }

    private static ServerPlayer teamActor(CommandContext<CommandSourceStack> ctx) {
        return ctx.getSource().getEntity() instanceof ServerPlayer sp ? sp : null;
    }

    private static com.storynpcs.service.PlayerProgressionActionRequest teamRequest(
            CommandContext<CommandSourceStack> ctx, String operation, ServerPlayer subject) {
        ServerPlayer actor = teamActor(ctx);
        return new com.storynpcs.service.PlayerProgressionActionRequest(
                operation, actor != null ? "player" : "command",
                actor != null ? actor.getUUID() : null, subject.getUUID(),
                UUID.randomUUID(), Right.PLAYERS.has(ctx.getSource()) ? 2 : 0);
    }

    private static int teamResult(CommandContext<CommandSourceStack> ctx,
                                  com.storynpcs.service.AuthorizedActionResult result,
                                  String success) {
        if (!result.applied()) {
            String reason = result.decision() != null && !result.decision().allowed()
                    ? result.decision().message() : "not applicable";
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.team_action_failed", reason));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(success), true);
        return 1;
    }

    private static int teamStatus(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = teamActor(ctx);
        if (player == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.team_commands_require_a_player"));
            return 0;
        }
        var service = mod(ctx).getApplicationService();
        var store = service.getTeamProgressionStore();
        var prog = mod(ctx).getProgressionRepository().getOrCreate(player.getUUID());
        if (prog == null || prog.getTeamId() == null || store == null) {
            ctx.getSource().sendSuccess(() -> Component.translatable("command.storynpcs.not_in_a_team"), false);
            return 1;
        }
        try {
            var team = store.get(prog.getTeamId());
            if (team.isEmpty()) {
                ctx.getSource().sendSuccess(() -> Component.translatable("command.storynpcs.not_in_a_team"), false);
                return 1;
            }
            var t = team.get();
            StringBuilder sb = new StringBuilder("Team " + t.getTeamId()
                    + " - " + t.getMemberUuids().size() + " member(s)");
            if (player.getUUID().equals(t.getOwnerUuid())) sb.append(" (you own it)");
            t.getQuests().forEach((qid, state) -> sb.append("\n  ").append(qid)
                    .append(": ").append(state.getStatus()));
            ctx.getSource().sendSuccess(() -> Component.literal(sb.toString()), false);
            return 1;
        } catch (Exception e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.team_state_unavailable", e.getMessage()));
            return 0;
        }
    }

    private static int teamCreate(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = teamActor(ctx);
        if (player == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.team_commands_require_a_player"));
            return 0;
        }
        var result = mod(ctx).getApplicationService()
                .teamCreate(teamRequest(ctx, "team.create", player));
        return teamResult(ctx, result, "Team created - invite members with /storynpcs party invite <player>");
    }

    /** What a member of a party wants to do with another player; the answer is told by PartyActions. */
    private interface PartyVerb {
        boolean run(com.storynpcs.runtime.party.PartyActions party, ServerPlayer player) throws CommandSyntaxException;
    }

    private static com.mojang.brigadier.Command<CommandSourceStack> party(PartyVerb verb) {
        return ctx -> {
            ServerPlayer player = teamActor(ctx);
            if (player == null) {
                ctx.getSource().sendFailure(Component.translatable("command.storynpcs.team_commands_require_a_player"));
                return 0;
            }
            return verb.run(mod(ctx).getPartyActions(), player) ? 1 : 0;
        };
    }

    /** Invite, join and leave have the same words under {@code party} and the older {@code team}. */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> partyInvite() {
        return Commands.literal("invite").then(Commands.argument("player", EntityArgument.player())
                .executes(ctx -> party((party, player) ->
                        party.invite(player, EntityArgument.getPlayer(ctx, "player"))).run(ctx)));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> partyAnswer(
            String literal, boolean accept) {
        return Commands.literal(literal).then(Commands.argument("player", StringArgumentType.word())
                .suggests((ctx, builder) -> {
                    ServerPlayer player = teamActor(ctx);
                    return player == null ? builder.buildFuture()
                            : net.minecraft.commands.SharedSuggestionProvider.suggest(
                                    mod(ctx).getPartyActions().inviterNames(player), builder);
                })
                .executes(ctx -> party((party, player) -> {
                    UUID from = party.inviterNamed(player, StringArgumentType.getString(ctx, "player"));
                    return accept ? party.accept(player, from) : party.decline(player, from);
                }).run(ctx)));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> partyMember(
            String literal, boolean remove) {
        return Commands.literal(literal).then(Commands.argument("player", StringArgumentType.word())
                .suggests((ctx, builder) -> {
                    ServerPlayer player = teamActor(ctx);
                    return player == null ? builder.buildFuture()
                            : net.minecraft.commands.SharedSuggestionProvider.suggest(
                                    mod(ctx).getPartyActions().namesOfMembers(player).keySet(), builder);
                })
                .executes(ctx -> party((party, player) -> {
                    UUID member = party.memberNamed(player, StringArgumentType.getString(ctx, "player"));
                    return remove ? party.remove(player, member) : party.makeLeader(player, member);
                }).run(ctx)));
    }

    /** The {@code party} subtree: what the party window does, for the keyboard. */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> partyCommands() {
        return Commands.literal("party")
                .executes(ctx -> openPanel(ctx, com.storynpcs.service.PlayerPanelViews.PANEL_PARTY))
                .then(partyInvite())
                .then(partyAnswer("accept", true))
                .then(partyAnswer("decline", false))
                .then(partyMember("remove", true))
                .then(partyMember("leader", false))
                .then(Commands.literal("leave").executes(party((party, player) -> party.leave(player))));
    }

    /** The window with a reward that the player has not picked yet. */
    private static int openRewards(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        if (mod(ctx).getQuestWorldTracker().rewardChoices().open(player)) return 1;
        ctx.getSource().sendFailure(Component.translatable("command.storynpcs.rewards.none_waiting"));
        return 0;
    }

    private static int teamShare(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = teamActor(ctx);
        if (player == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.team_commands_require_a_player"));
            return 0;
        }
        boolean share = BoolArgumentType.getBool(ctx, "faction_points");
        var result = mod(ctx).getApplicationService()
                .teamSetSharing(teamRequest(ctx, "team.share", player), share);
        return teamResult(ctx, result,
                "Faction-point sharing " + (share ? "enabled" : "disabled") + " for your team");
    }

    private static int resetQuest(CommandContext<CommandSourceStack> ctx, ServerPlayer targetPlayer) {
        ServerPlayer player = targetPlayer;
        if (player == null) {
            if (ctx.getSource().getEntity() instanceof ServerPlayer sp) {
                player = sp;
            } else {
                ctx.getSource().sendFailure(Component.translatable("command.storynpcs.player_must_be_specified_when_executed"));
                return 0;
            }
        }
        NamespacedId id = getNamespacedId(ctx, "quest_id");
        try {
            var service = mod(ctx).getApplicationService();
            UUID actorUuid = ctx.getSource().getEntity() instanceof ServerPlayer actor
                    ? actor.getUUID() : null;
            var request = com.storynpcs.service.QuestProgressionMutationRequest.reset(
                    "command", actorUuid, player.getUUID(), id,
                    service.currentQuestProgressionRevision(player.getUUID()), UUID.randomUUID(),
                    Right.PLAYERS.has(ctx.getSource()) ? 2 : 0);
            var result = service.mutateQuestProgression(request);
            if (result.hasErrors()) {
                ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.failed_to_reset_quest", result.formatReport()));
                return 0;
            }
            if (!result.applied()) {
                ctx.getSource().sendFailure(Component.literal(result.formatReport()));
                return 0;
            }
            ServerPlayer finalPlayer = player;
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.reset_quest_for_it_can_be", id, finalPlayer.getScoreboardName()), true);
            return 1;
        } catch (Exception e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.failed_to_reset_quest", e.getMessage()));
            return 0;
        }
    }

    /** {@code quest objectives <quest_id> [player]} — report per-objective progress. */
    private static int reportQuestObjectives(CommandContext<CommandSourceStack> ctx, ServerPlayer targetPlayer) {
        ServerPlayer player = resolvePlayer(ctx, targetPlayer);
        if (player == null) return 0;
        NamespacedId id = getNamespacedId(ctx, "quest_id");
        StoryNpcs mod = mod(ctx);
        var quest = mod.getRegistry().getQuest(id).orElse(null);
        if (quest == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.quest_not_found_2", id));
            return 0;
        }
        var repo = mod.getProgressionRepository();
        var prog = repo.getOrCreate(player.getUUID());
        var state = prog.peekQuestState(id);
        var objectives = quest.getObjectives();
        if (objectives.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.quest_defines_no_objectives", id), false);
            return 0;
        }
        var finalPlayer = player;
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.objectives_for", id, finalPlayer.getScoreboardName()), false);
        for (var objective : objectives) {
            int count = state.getCount(objective.getId());
            int required = objective.getRequiredCount();
            ctx.getSource().sendSuccess(() -> Component.literal(
                    "  " + objective.getId() + ": " + count + "/" + required), false);
        }
        return objectives.size();
    }

    /** {@code quest progress <quest_id> <objective_id> <amount> [player]} — adds to the count. */
    private static int setQuestProgress(CommandContext<CommandSourceStack> ctx, ServerPlayer targetPlayer) {
        ServerPlayer player = resolvePlayer(ctx, targetPlayer);
        if (player == null) return 0;
        NamespacedId id = getNamespacedId(ctx, "quest_id");
        String objectiveId = StringArgumentType.getString(ctx, "objective_id");
        int amount = IntegerArgumentType.getInteger(ctx, "amount");
        try {
            var service = mod(ctx).getApplicationService();
            UUID actorUuid = ctx.getSource().getEntity() instanceof ServerPlayer actor
                    ? actor.getUUID() : null;
            var request = com.storynpcs.service.QuestProgressionMutationRequest.progress(
                    "command", actorUuid, player.getUUID(), id, objectiveId, amount,
                    service.currentQuestProgressionRevision(player.getUUID()), UUID.randomUUID(),
                    Right.PLAYERS.has(ctx.getSource()) ? 2 : 0);
            var result = service.mutateQuestProgression(request);
            if (!result.applied()) {
                ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.failed_to_set_quest_progress", result.formatReport()));
                return 0;
            }
            ServerPlayer finalPlayer = player;
            int count = mod(ctx).getProgressionRepository().getOrCreate(player.getUUID())
                    .peekQuestState(id).getCount(objectiveId);
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.added_objective_progress",
                    amount, objectiveId, id, finalPlayer.getScoreboardName(), count), true);
            return 1;
        } catch (Exception e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.failed_to_set_quest_progress", e.getMessage()));
            return 0;
        }
    }

    private static int completeQuest(CommandContext<CommandSourceStack> ctx, ServerPlayer targetPlayer) {
        ServerPlayer player = targetPlayer;
        if (player == null) {
            if (ctx.getSource().getEntity() instanceof ServerPlayer sp) {
                player = sp;
            } else {
                ctx.getSource().sendFailure(Component.translatable("command.storynpcs.player_must_be_specified_when_executed"));
                return 0;
            }
        }
        NamespacedId id = getNamespacedId(ctx, "quest_id");
        try {
            var service = mod(ctx).getApplicationService();
            UUID actorUuid = ctx.getSource().getEntity() instanceof ServerPlayer actor
                    ? actor.getUUID() : null;
            QuestCompletionResult result = service.completeQuest(
                    new com.storynpcs.service.QuestCompletionMutationRequest(
                            "command", actorUuid, player.getUUID(), id,
                            service.currentQuestProgressionRevision(player.getUUID()), UUID.randomUUID(),
                            Right.PLAYERS.has(ctx.getSource()) ? 2 : 0));
            ServerPlayer finalPlayer = player;
            CompletionFeedback feedback = completionFeedback(id, finalPlayer.getScoreboardName(), result);
            if (feedback.success()) {
                ctx.getSource().sendSuccess(() -> Component.literal(feedback.message()), true);
                return 1;
            }
            ctx.getSource().sendFailure(Component.literal(feedback.message()));
            return 0;
        } catch (Exception e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.failed_to_complete_quest", e.getMessage()));
            return 0;
        }
    }

    static CompletionFeedback completionFeedback(
            NamespacedId questId, String playerName, QuestCompletionResult result) {
        return switch (result.outcome()) {
            case COMPLETED -> new CompletionFeedback(true,
                    String.format("Completed quest '%s' for %s", questId, playerName));
            case ALREADY_COMPLETED -> new CompletionFeedback(true,
                    String.format("Quest '%s' was already completed for %s", questId, playerName));
            case REJECTED -> new CompletionFeedback(false,
                    String.format("Could not complete quest '%s' for %s: %s", questId, playerName, result.code()));
            case FAILED -> new CompletionFeedback(false,
                    String.format("Quest '%s' failed for %s after applying %d rewards: %s",
                            questId, playerName, result.rewardsApplied(), result.code()));
        };
    }

    record CompletionFeedback(boolean success, String message) {}

    /**
     * /storynpcs quest create — scaffolds a minimal valid quest (one placeholder
     * CUSTOM objective, required by the validator) through the service layer.
     */
    private static int createQuest(CommandContext<CommandSourceStack> ctx, String title) {
        NamespacedId id = getNamespacedId(ctx, "quest_id");
        StoryNpcs mod = mod(ctx);
        var result = mod.getApplicationService().createQuest(
                commandMutationRequest(ctx, mod.getApplicationService(), "quest", "create", id), title);
        if (!result.applied()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.quest_creation_failed", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.created_quest_persisted_to_yaml_add",
                    id, (title != null ? " ('" + title + "')" : ""), id), true);
        return 1;
    }

    /**
     * /storynpcs quest set — description/category/repeatType. repeatType is validated
     * against the domain enum; category is a free-form label per the domain model.
     */
    private static int setQuestField(CommandContext<CommandSourceStack> ctx, String field) {
        NamespacedId id = getNamespacedId(ctx, "quest_id");
        String value = StringArgumentType.getString(ctx, "value").trim();
        StoryNpcs mod = mod(ctx);
        var questOpt = mod.getRegistry().getQuest(id);
        if (questOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.quest_not_found_2", id));
            return 0;
        }
        Quest.RepeatType repeatType = null;
        if ("repeatType".equals(field)) {
            try {
                repeatType = Quest.RepeatType.fromString(value.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.invalid_repeattype_expected_normal_repeatable_daily", value));
                return 0;
            }
        } else if (field.equals("timeLimit") && QuestTime.parse(value).isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.quest.time_limit_invalid", value));
            return 0;
        } else if (!List.of("description", "category", "timeLimit").contains(field)) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.unknown_quest_field", field));
            return 0;
        }
        Quest.RepeatType finalRepeatType = repeatType;
        var result = mutateQuest(ctx, mod.getApplicationService(), id, quest -> {
            switch (field) {
                case "description" -> quest.setDescription(value);
                case "category" -> quest.setCategory(value);
                case "repeatType" -> quest.setRepeatType(finalRepeatType);
                case "timeLimit" -> quest.setTimeLimitSeconds(QuestTime.parse(value).orElseThrow());
                default -> throw new IllegalArgumentException("Unknown quest field: " + field);
            }
        });
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.set_of_to_persisted_to_yaml", field, id, value), true);
        return 1;
    }

    /**
     * /storynpcs quest objective add — objective ids are auto-generated as
     * obj_1, obj_2, ... unique within the quest (the issue's grammar carries no
     * explicit id argument).
     */
    private static int addQuestObjective(CommandContext<CommandSourceStack> ctx) {
        String typeRaw = StringArgumentType.getString(ctx, "type");
        QuestObjective.Type type;
        try {
            type = QuestObjective.Type.valueOf(typeRaw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.invalid_objective_type_expected_kill_entity", typeRaw));
            return 0;
        }
        return addQuestObjective(ctx, type, "", StringArgumentType.getString(ctx, "target").trim(),
                IntegerArgumentType.getInteger(ctx, "requiredCount"));
    }

    private static int addEscort(CommandContext<CommandSourceStack> ctx) {
        QuestObjective escort = new QuestObjective("", QuestObjective.Type.ESCORT_NPC,
                getNamespacedId(ctx, "target").toString(), 1);
        escort.setDestination(StringArgumentType.getString(ctx, "destination"));
        return addQuestObjective(ctx, escort);
    }

    /** Who attacks during a step, how many and how often, and where an escort goes. */
    private static int setQuestObjective(CommandContext<CommandSourceStack> ctx, String field) {
        NamespacedId id = getNamespacedId(ctx, "quest_id");
        String step = StringArgumentType.getString(ctx, "objective_id");
        String value = StringArgumentType.getString(ctx, "value").trim();
        var quest = mod(ctx).getRegistry().getQuest(id).orElse(null);
        if (quest == null || quest.getObjectives().stream().noneMatch(o -> step.equals(o.getId()))) {
            ctx.getSource().sendFailure(quest == null
                    ? Component.translatableEscape("command.storynpcs.quest_not_found_2", id)
                    : Component.translatableEscape("command.storynpcs.quest_has_no_objective", id, step));
            return 0;
        }
        int number = value.matches("[0-9]{1,4}") ? Integer.parseInt(value) : -1;
        var result = mutateQuest(ctx, mod(ctx).getApplicationService(), id, changed -> changed.getObjectives().stream()
                .filter(o -> step.equals(o.getId())).forEach(o -> {
                    switch (field) {
                        case "destination" -> o.setDestination(value);
                        case "enemies" -> o.setEnemies(List.of(value.split("[,\\s]+")));
                        case "enemyCount" -> o.setEnemyCount(number);
                        default -> o.setAmbushes(number);
                    }
                }));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.set_of_to_persisted_to_yaml",
                field, id + " " + step, value), true);
        return 1;
    }

    private static int addQuestObjective(CommandContext<CommandSourceStack> ctx, QuestObjective.Type type,
                                         String customType, String target, int count) {
        QuestObjective added = new QuestObjective("", type, target, count);
        added.setCustomType(customType);
        return addQuestObjective(ctx, added);
    }

    private static int addQuestObjective(CommandContext<CommandSourceStack> ctx, QuestObjective added) {
        NamespacedId id = getNamespacedId(ctx, "quest_id");
        StoryNpcs mod = mod(ctx);
        if (added.getTarget().isEmpty()) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.objective_target_must_not_be_blank"));
            return 0;
        }
        var questOpt = mod.getRegistry().getQuest(id);
        if (questOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.quest_not_found_2", id));
            return 0;
        }
        String objId = nextObjectiveId(questOpt.get());
        added.setId(objId);
        var result = mutateQuest(ctx, mod.getApplicationService(), id, quest -> quest.getObjectives().add(added));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.added_objective_x_to_quest_persisted", objId,
                kindOr(added.getCustomType(), added.getType()), added.getTarget(), added.getRequiredCount(), id), true);
        return 1;
    }

    /**
     * /storynpcs quest gui [quest_id] — opens the quest editor client-side.
     * Empty id opens the browsable list; a given id opens that quest directly.
     */
    private static int openQuestGui(CommandContext<CommandSourceStack> ctx, NamespacedId questId) {
        if (!(ctx.getSource().getEntity() instanceof ServerPlayer player)) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.the_quest_editor_can_only_be"));
            return 0;
        }
        StoryNpcs mod = mod(ctx);
        if (questId != null && mod.getRegistry().getQuest(questId).isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.quest_not_found_2", questId));
            return 0;
        }
        com.storynpcs.network.EditorOpener.openQuests(player, mod, questId);
        ctx.getSource().sendSuccess(() -> Component.literal(questId != null
                ? "[StoryNPCs] Opening quest editor for '" + questId + "'."
                : "[StoryNPCs] Opening quest browser."), false);
        return 1;
    }

    private static String nextObjectiveId(Quest quest) {
        int n = 1;
        Set<String> existing = new HashSet<>();
        for (QuestObjective o : quest.getObjectives()) existing.add(o.getId());
        while (existing.contains("objective_" + n)) n++;
        return "objective_" + n;
    }

    /** /storynpcs quest objective remove — removes an objective by its generated id. */
    private static int removeQuestObjective(CommandContext<CommandSourceStack> ctx) {
        NamespacedId id = getNamespacedId(ctx, "quest_id");
        String objectiveId = StringArgumentType.getString(ctx, "objective_id");
        StoryNpcs mod = mod(ctx);
        var questOpt = mod.getRegistry().getQuest(id);
        if (questOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.quest_not_found_2", id));
            return 0;
        }
        Quest quest = questOpt.get();
        QuestObjective removed = null;
        for (var o : quest.getObjectives()) {
            if (o.getId().equals(objectiveId)) { removed = o; break; }
        }
        if (removed == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.quest_has_no_objective", id, objectiveId));
            return 0;
        }
        var result = mutateQuest(ctx, mod.getApplicationService(), id,
                updated -> updated.getObjectives().removeIf(o -> o.getId().equals(objectiveId)));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed_a_quest_needs_at", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.removed_objective_from_quest_persisted_to", objectiveId, id), true);
        return 1;
    }

    /**
     * /storynpcs quest reward add — rewards have no id field in the domain model;
     * removal is by 1-based list index as shown by `quest info`.
     */
    private static int addQuestReward(CommandContext<CommandSourceStack> ctx) {
        String typeRaw = StringArgumentType.getString(ctx, "type");
        QuestReward.Type type;
        try {
            type = QuestReward.Type.valueOf(typeRaw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.invalid_reward_type_expected_experience_item", typeRaw));
            return 0;
        }
        return addQuestReward(ctx, type, "", StringArgumentType.getString(ctx, "target").trim(),
                IntegerArgumentType.getInteger(ctx, "amount"));
    }

    private static int addQuestReward(CommandContext<CommandSourceStack> ctx, QuestReward.Type type,
                                      String customType, String target, int amount) {
        NamespacedId id = getNamespacedId(ctx, "quest_id");
        StoryNpcs mod = mod(ctx);
        if (target.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.reward_target_must_not_be_blank"));
            return 0;
        }
        if (type == QuestReward.Type.COMMAND && !Right.ADMIN.has(ctx.getSource())) {
            ctx.getSource().sendFailure(PlayerText.of("command.storynpcs.commands_need_admin", Right.ADMIN.nodeName()));
            return 0;
        }
        var questOpt = mod.getRegistry().getQuest(id);
        if (questOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.quest_not_found_2", id));
            return 0;
        }
        QuestReward added = new QuestReward(type, target, amount);
        added.setCustomType(customType);
        var result = mutateQuest(ctx, mod.getApplicationService(), id, quest -> quest.getRewards().add(added));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.added_reward_x_to_quest_persisted",
                    questOpt.get().getRewards().size() + 1, customType.isEmpty() ? type : customType, target, amount, id), true);
        return 1;
    }

    /** /storynpcs quest reward remove — removes a reward by its 1-based index. */
    private static int removeQuestReward(CommandContext<CommandSourceStack> ctx) {
        NamespacedId id = getNamespacedId(ctx, "quest_id");
        int index = IntegerArgumentType.getInteger(ctx, "index");
        StoryNpcs mod = mod(ctx);
        var questOpt = mod.getRegistry().getQuest(id);
        if (questOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.quest_not_found_2", id));
            return 0;
        }
        Quest quest = questOpt.get();
        if (index > quest.getRewards().size()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.quest_only_has_reward_s_index", id, quest.getRewards().size(), index));
            return 0;
        }
        QuestReward removed = quest.getRewards().get(index - 1);
        var result = mutateQuest(ctx, mod.getApplicationService(), id,
                updated -> updated.getRewards().remove(index - 1));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.removed_reward_from_quest_persisted_to",
                    index, removed.getType(), removed.getTarget(), id), true);
        return 1;
    }

    /**
     * /storynpcs quest delete — removes the quest definition via the application
     * service (registry + YAML file). Dialogue graphs are captured BEFORE deletion
     * so the admin is warned about dangling START_QUEST actions.
     */
    private static int deleteQuest(CommandContext<CommandSourceStack> ctx) {
        NamespacedId id = getNamespacedId(ctx, "quest_id");
        StoryNpcs mod = mod(ctx);
        var service = mod.getApplicationService();
        List<NamespacedId> referencing = service.findDialoguesStartingQuest(id);
        var result = service.deleteQuest(commandMutationRequest(ctx, service, "quest", "delete", id));
        if (!result.applied()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.quest_deletion_rejected", result.diagnostics().formatReport(3)));
            return 0;
        }
        if (!referencing.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.warning_dialogue_s_still_start_quest", referencing.size(), id, referencing), true);
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.deleted_quest_removed_from_registry_and", id), true);
        return 1;
    }

    /** /storynpcs faction create — scaffolds a faction with domain defaults. */
    private static int createFaction(CommandContext<CommandSourceStack> ctx, String name) {
        NamespacedId id = getNamespacedId(ctx, "faction_id");
        StoryNpcs mod = mod(ctx);
        var result = mod.getApplicationService().createFaction(
                commandMutationRequest(ctx, mod.getApplicationService(), "faction", "create", id), name);
        if (!result.applied()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.faction_creation_failed", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.created_faction_persisted_to_yaml_tune",
                    id, (name != null ? " ('" + name + "')" : ""), id), true);
        return 1;
    }

    /**
     * /storynpcs faction configure — defaultPoints/hostileThreshold/friendlyThreshold.
     * Threshold consistency (hostile &lt; friendly) is enforced by the service so the
     * GUI authoring path gets the same guarantee.
     */
    private static int configureFaction(CommandContext<CommandSourceStack> ctx, String field) {
        NamespacedId id = getNamespacedId(ctx, "faction_id");
        int value = IntegerArgumentType.getInteger(ctx, "value");
        StoryNpcs mod = mod(ctx);
        var factionOpt = mod.getRegistry().getFaction(id);
        if (factionOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.faction_not_found", id));
            return 0;
        }
        if (!field.equals("defaultPoints") && !field.equals("hostileThreshold") && !field.equals("friendlyThreshold")) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.unknown_faction_field", field));
            return 0;
        }
        var result = mutateFaction(ctx, mod.getApplicationService(), id, faction -> {
            switch (field) {
                case "defaultPoints" -> faction.setDefaultPoints(value);
                case "hostileThreshold" -> faction.setHostileThreshold(value);
                case "friendlyThreshold" -> faction.setFriendlyThreshold(value);
                default -> throw new IllegalArgumentException("Unknown faction field: " + field);
            }
        });
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.set_of_to_persisted_to_yaml_2", field, id, value), true);
        return 1;
    }

    /**
     * /storynpcs faction gui [faction_id] — opens the faction editor client-side.
     * Empty id opens the browsable list; a given id opens that faction directly.
     */
    private static int openFactionGui(CommandContext<CommandSourceStack> ctx, NamespacedId factionId) {
        if (!(ctx.getSource().getEntity() instanceof ServerPlayer player)) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.the_faction_editor_can_only_be"));
            return 0;
        }
        StoryNpcs mod = mod(ctx);
        if (factionId != null && mod.getRegistry().getFaction(factionId).isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.faction_not_found", factionId));
            return 0;
        }
        com.storynpcs.network.EditorOpener.openFactions(player, mod, factionId);
        ctx.getSource().sendSuccess(() -> Component.literal(factionId != null
                ? "[StoryNPCs] Opening faction editor for '" + factionId + "'."
                : "[StoryNPCs] Opening faction browser."), false);
        return 1;
    }

    /**
     * /storynpcs faction delete — repairs references and deletes the faction in one
     * canonical service operation, with a detached-snapshot rollback on write failure.
     */
    private static int deleteFaction(CommandContext<CommandSourceStack> ctx) {
        NamespacedId id = getNamespacedId(ctx, "faction_id");
        StoryNpcs mod = mod(ctx);
        var service = mod.getApplicationService();
        NamespacedId fallback = null;
        try {
            fallback = getNamespacedId(ctx, "fallback_id");
        } catch (IllegalArgumentException noFallbackArg) {
            // Overload without the fallback argument — plan must be viable without one.
        }
        // FactionDeletionPlanner: primary NPC bindings need a fallback,
        // matrix entries are stripped, and other dependents must be repaired first.
        var registry = mod.getRegistry();
        var npcs = new java.util.ArrayList<>(registry.getAllNpcs());
        var factions = new java.util.ArrayList<>(registry.getAllFactions());
        var planner = new com.storynpcs.domain.faction.FactionDeletionPlanner();
        var plan = planner.plan(id, npcs, new java.util.ArrayList<>(registry.getAllTemplates()), factions,
                new java.util.ArrayList<>(registry.getAllDialogues()),
                new java.util.ArrayList<>(registry.getAllQuests()),
                new java.util.ArrayList<>(registry.getAllTransportLocations()), fallback);
        if (!plan.viable()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.faction_deletion_blocked", String.join("\n ", plan.diagnostics())));
            return 0;
        }
        var result = service.deleteFactionWithRepairs(
                commandMutationRequest(ctx, service, "faction", "delete", id),
                plan.fallbackFactionId());
        if (!result.applied()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.faction_deletion_rejected", result.formatReport(5)));
            return 0;
        }
        if (plan.hasReferences()) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.repaired_faction_reference_s_before_deletion", plan.references().size()), true);
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.deleted_faction_removed_from_registry_and", id), true);
        return 1;
    }

    // ── Behavior rule handlers (issue #19) ──────────────────────────────────

    private static final List<String> RULE_CONDITION_TYPES = List.of(
            "always", "actor_is_player", "faction_standing", "health_percent", "strike_count");
    private static final List<String> RULE_ACTION_TYPES = List.of(
            "send_message", "add_threat", "shout_alert", "yield_combat", "change_stance", "adjust_faction");

    /** /storynpcs npc rule list — readable rule summary with clickable remove. */
    private static int listNpcRules(CommandContext<CommandSourceStack> ctx) {
        NamespacedId id = getNamespacedId(ctx, "npc_id");
        StoryNpcs mod = mod(ctx);
        var npcOpt = mod.getRegistry().getNpc(id);
        if (npcOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found_2", id));
            return 0;
        }
        List<com.storynpcs.domain.rule.BehaviorRule> rules = npcOpt.get().getRules();
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.rules_on", id, rules.size()), false);
        for (int i = 0; i < rules.size(); i++) {
            var rule = rules.get(i);
            final int idx = i + 1;
            MutableComponent line = Component.translatableEscape("command.storynpcs.if",
                    idx, rule.getTrigger(), describeRuleConditions(rule), describeRuleActions(rule))
                    .append(clickable(" §c[Remove]",
                            "/storynpcs npc rule remove " + id + " " + idx,
                            ClickEvent.Action.SUGGEST_COMMAND, "Remove rule #" + idx + " from '" + id + "'"));
            ctx.getSource().sendSuccess(() -> line, false);
        }
        if (rules.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable("command.storynpcs.none_add_one_via_storynpcs_npc"), false);
        }
        return rules.size();
    }

    /** /storynpcs npc rule remove — 1-based index into npc.getRules(). */
    private static int removeNpcRule(CommandContext<CommandSourceStack> ctx) {
        NamespacedId id = getNamespacedId(ctx, "npc_id");
        int index = IntegerArgumentType.getInteger(ctx, "index");
        StoryNpcs mod = mod(ctx);
        var npcOpt = mod.getRegistry().getNpc(id);
        if (npcOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found_2", id));
            return 0;
        }
        NpcDefinition npc = npcOpt.get();
        List<com.storynpcs.domain.rule.BehaviorRule> rules = npc.getRules();
        if (index < 1 || index > rules.size()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_only_has_rule_s_index", id, rules.size(), index));
            return 0;
        }
        var removed = rules.get(index - 1);
        var result = mutateNpc(ctx, mod.getApplicationService(), id,
                updated -> updated.getRules().remove(index - 1));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.removed_rule_from_npc_persisted_to",
                    index, describeRuleConditions(removed), describeRuleActions(removed), id), true);
        return 1;
    }

    /** /storynpcs npc rule add — builds a one-condition/one-action rule and persists via saveNpc. */
    private static int addNpcRule(CommandContext<CommandSourceStack> ctx, String cond, String condOp, String act) {
        NamespacedId id = getNamespacedId(ctx, "npc_id");
        StoryNpcs mod = mod(ctx);
        var npcOpt = mod.getRegistry().getNpc(id);
        if (npcOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found_2", id));
            return 0;
        }

        com.storynpcs.domain.rule.TriggerType trigger;
        String triggerRaw = StringArgumentType.getString(ctx, "trigger");
        try {
            trigger = com.storynpcs.domain.rule.TriggerType.valueOf(triggerRaw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.unknown_trigger_valid_on_damaged_on", triggerRaw));
            return 0;
        }

        com.storynpcs.domain.rule.condition.RuleCondition condition;
        com.storynpcs.domain.rule.action.RuleAction action;
        try {
            condition = buildRuleCondition(ctx, cond, condOp);
            action = buildRuleAction(ctx, act);
        } catch (IllegalArgumentException e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.conditions_actions",
                    e.getMessage(), RULE_CONDITION_TYPES, RULE_ACTION_TYPES));
            return 0;
        } catch (CommandSyntaxException e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.bad_rule_argument", e.getMessage()));
            return 0;
        }

        NpcDefinition npc = npcOpt.get();
        var rule = new com.storynpcs.domain.rule.BehaviorRule(nextRuleId(npc), trigger);
        if (condition != null) {
            rule.addCondition(condition);
        }
        rule.addAction(action);

        var result = mutateNpc(ctx, mod.getApplicationService(), id,
                updated -> updated.getRules().add(rule));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.added_rule_to_on_if_persisted",
                    rule.getId(), id, trigger, describeRuleConditions(rule), describeRuleActions(rule)), true);
        return 1;
    }

    // ---- npc ability commands (#147) ----

    private static com.storynpcs.domain.ability.AbilityTrigger defaultTrigger(
            com.storynpcs.domain.ability.AbilityType type) {
        return switch (type) {
            case BLOCK -> com.storynpcs.domain.ability.AbilityTrigger.DAMAGED;
            case SMASH -> com.storynpcs.domain.ability.AbilityTrigger.ATTACK;
            default -> com.storynpcs.domain.ability.AbilityTrigger.UPDATE;
        };
    }

    private static com.storynpcs.domain.ability.AbilityTrigger parseTrigger(
            com.storynpcs.domain.ability.AbilityType type, CommandContext<CommandSourceStack> ctx) {
        String raw;
        try {
            raw = StringArgumentType.getString(ctx, "trigger");
        } catch (IllegalArgumentException notBound) {
            return defaultTrigger(type);
        }
        var trigger = com.storynpcs.domain.ability.AbilityTrigger.valueOf(raw.trim().toUpperCase());
        if (!type.allows(trigger)) {
            throw new IllegalArgumentException("'" + type + "' cannot use trigger '" + trigger
                    + "' - allowed: " + type.allowedTriggers());
        }
        return trigger;
    }

    /** Whether the command that is running has an argument of this name. */
    private static boolean has(CommandContext<CommandSourceStack> ctx, String argument) {
        return ctx.getNodes().stream().anyMatch(node -> node.getNode().getName().equals(argument));
    }

    private static int addNpcSpell(CommandContext<CommandSourceStack> ctx) { return addNpcAbility(ctx); }

    private static int addNpcAbility(CommandContext<CommandSourceStack> ctx) {
        NamespacedId id = getNamespacedId(ctx, "npc_id");
        StoryNpcs mod = mod(ctx);
        if (mod.getRegistry().getNpc(id).isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found_2", id));
            return 0;
        }

        boolean isSpell = has(ctx, "spell") && !has(ctx, "type");
        com.storynpcs.domain.ability.AbilityType type;
        try {
            type = isSpell ? com.storynpcs.domain.ability.AbilityType.SPELL : com.storynpcs.domain.ability.AbilityType.valueOf(
                    StringArgumentType.getString(ctx, "type").trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.unknown_ability_type_valid_block_pull"));
            return 0;
        }

        com.storynpcs.domain.ability.AbilityTrigger trigger;
        try {
            trigger = parseTrigger(type, ctx);
        } catch (IllegalArgumentException e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.text", e.getMessage()));
            return 0;
        }

        long cooldown;
        double chance;
        try {
            cooldown = IntegerArgumentType.getInteger(ctx, "cooldown_ticks");
        } catch (IllegalArgumentException notBound) {
            cooldown = isSpell ? 100 : 40;
        }
        try {
            chance = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "chance");
        } catch (IllegalArgumentException notBound) {
            chance = 1.0;
        }

        var ability = new com.storynpcs.domain.ability.NpcAbility(type, trigger);
        ability.setCooldownTicks(cooldown);
        ability.setChance(chance);
        if (isSpell) {
            ability.setSpell(ResourceLocationArgument.getId(ctx, "spell").toString());
            ability.setLevel(has(ctx, "level") ? IntegerArgumentType.getInteger(ctx, "level") : 1);
        }

        var result = mutateNpc(ctx, mod.getApplicationService(), id,
                updated -> updated.getAbilities().add(ability));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        long finalCooldown = cooldown;
        double finalChance = chance;
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.added_ability_on_cooldown_t_chance",
                    type, trigger, finalCooldown, String.format("%.2f", finalChance), id), true);
        return 1;
    }

    private static int setNpcAbilityParam(CommandContext<CommandSourceStack> ctx) {
        NamespacedId id = getNamespacedId(ctx, "npc_id");
        StoryNpcs mod = mod(ctx);
        var npcOpt = mod.getRegistry().getNpc(id);
        if (npcOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found_2", id));
            return 0;
        }
        int index = IntegerArgumentType.getInteger(ctx, "index") - 1;
        var abilities = npcOpt.get().getAbilities();
        if (index < 0 || index >= abilities.size()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.ability_index_out_of_range_has", id, abilities.size()));
            return 0;
        }
        String param = StringArgumentType.getString(ctx, "param").trim().toLowerCase();
        double value = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "value");

        java.util.function.Consumer<com.storynpcs.domain.ability.NpcAbility> setter =
                switch (param) {
                    case "range" -> a -> a.setRange(value);
                    case "strength" -> a -> a.setStrength(value);
                    case "damage_multiplier" -> a -> a.setDamageMultiplier(value);
                    case "duration_ticks" -> a -> a.setDurationTicks((int) value);
                    case "amplifier" -> a -> a.setAmplifier((int) value);
                    case "bonus_damage" -> a -> a.setBonusDamage(value);
                    case "cooldown_ticks" -> a -> a.setCooldownTicks((long) value);
                    case "chance" -> a -> a.setChance(value);
                    case "level" -> a -> a.setLevel((int) value);
                    case "below_health_percent" -> a -> a.setBelowHealthPercent((int) value);
                    default -> null;
                };
        if (setter == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.unknown_param_valid_range_strength_damage", param));
            return 0;
        }

        var result = mutateNpc(ctx, mod.getApplicationService(), id,
                updated -> setter.accept(updated.getAbilities().get(index)));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.set_on_ability_of_persisted_to", param, value, index + 1, id), true);
        return 1;
    }

    private static int removeNpcAbility(CommandContext<CommandSourceStack> ctx) {
        NamespacedId id = getNamespacedId(ctx, "npc_id");
        StoryNpcs mod = mod(ctx);
        var npcOpt = mod.getRegistry().getNpc(id);
        if (npcOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found_2", id));
            return 0;
        }
        int index = IntegerArgumentType.getInteger(ctx, "index") - 1;
        var abilities = npcOpt.get().getAbilities();
        if (index < 0 || index >= abilities.size()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.ability_index_out_of_range_has", id, abilities.size()));
            return 0;
        }
        var removed = abilities.get(index);
        var result = mutateNpc(ctx, mod.getApplicationService(), id,
                updated -> updated.getAbilities().remove(index));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.removed_ability_from_persisted_to_yaml", removed.getType(), index + 1, id), true);
        return 1;
    }

    private static int listNpcAbilities(CommandContext<CommandSourceStack> ctx) {
        NamespacedId id = getNamespacedId(ctx, "npc_id");
        StoryNpcs mod = mod(ctx);
        var npcOpt = mod.getRegistry().getNpc(id);
        if (npcOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found_2", id));
            return 0;
        }
        var abilities = npcOpt.get().getAbilities();
        if (abilities.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.has_no_abilities_add_one_via", id), false);
            return 1;
        }
        StringBuilder sb = new StringBuilder("[StoryNPCs] Abilities of '" + id + "':");
        for (int i = 0; i < abilities.size(); i++) {
            var a = abilities.get(i);
            sb.append(String.format("%n  #%d %s on %s (cooldown %dt, chance %.2f)",
                    i + 1, a.getType(), a.getTrigger(), a.getCooldownTicks(), a.getChance()));
            if (a.getSpell() != null) sb.append(String.format(" %s level=%d", a.getSpell(), a.effectiveLevel()));
            if (a.getBelowHealthPercent() != null) sb.append(String.format(" health<=%d%%", a.getBelowHealthPercent()));
            if (a.getRange() != null) sb.append(String.format(" range=%.1f", a.getRange()));
            if (a.getStrength() != null) sb.append(String.format(" strength=%.1f", a.getStrength()));
            if (a.getDamageMultiplier() != null) sb.append(String.format(" dmgMult=%.2f", a.getDamageMultiplier()));
            if (a.getDurationTicks() != null) sb.append(String.format(" dur=%dt", a.getDurationTicks()));
            if (a.getAmplifier() != null) sb.append(String.format(" amp=%d", a.getAmplifier()));
            if (a.getBonusDamage() != null) sb.append(String.format(" bonus=%.1f", a.getBonusDamage()));
        }
        ctx.getSource().sendSuccess(() -> Component.literal(sb.toString()), false);
        return 1;
    }

    // ---- npc trade / bank role commands ----

    private static int enableTrader(CommandContext<CommandSourceStack> ctx, String marketName) {
        NpcDefinition npc = requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        if (npc.getTrader() != null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_is_already_a_trader_use",
                    npc.getId(), npc.getTrader().getMarketName()));
            return 0;
        }
        var trader = marketName != null
                ? new com.storynpcs.domain.role.trader.TraderRole(marketName)
                : new com.storynpcs.domain.role.trader.TraderRole();
        var result = mutateNpc(ctx, mod(ctx).getApplicationService(), npc.getId(), updated ->
                updated.setTrader(trader));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(formatTraderEnabledReceipt(npc.getId(), trader)), true);
        return 1;
    }

    static String formatTraderEnabledReceipt(
            NamespacedId npcId, com.storynpcs.domain.role.trader.TraderRole trader) {
        return String.format(
                "[StoryNPCs] NPC '%s' is now a trader ('%s'). Add stock via 'npc trade add'; players trade by right-clicking the NPC (when it has no dialogue).",
                npcId, trader.getMarketName());
    }

    private static int disableTrader(CommandContext<CommandSourceStack> ctx) {
        NpcDefinition npc = requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        if (npc.getTrader() == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_is_not_a_trader", npc.getId()));
            return 0;
        }
        var removed = npc.getTrader();
        var result = mutateNpc(ctx, mod(ctx).getApplicationService(), npc.getId(), updated -> updated.setTrader(null));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.removed_trader_role_from_npc_persisted", removed.getMarketName(), npc.getId()), true);
        return 1;
    }

    /** The offers of a shared shop are listed and changed at the NPC that owns it. */
    private static boolean failForSharedShop(CommandContext<CommandSourceStack> ctx, NpcDefinition npc) {
        if (npc.getTrader() == null || npc.getTrader().getSameShopAs() == null) return false;
        ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.shares_the_shop_of",
                npc.getId(), npc.getTrader().getSameShopAs()));
        return true;
    }

    private static int listTrades(CommandContext<CommandSourceStack> ctx) {
        NpcDefinition npc = requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        var trader = npc.getTrader();
        if (trader == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_is_not_a_trader_enable", npc.getId()));
            return 0;
        }
        if (failForSharedShop(ctx, npc)) return 0;
        var listings = trader.getListings();
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.trades_on",
                    npc.getId(), trader.getMarketName(), listings.size()), false);
        for (int i = 0; i < listings.size(); i++) {
            final int idx = i + 1;
            MutableComponent line = Component.literal(String.format(
                    " §7[%d] §f%s", idx, com.storynpcs.domain.role.trader.TradeSummaries.describe(listings.get(i))))
                    .append(clickable(" §c[Remove]",
                            "/storynpcs npc trade remove " + npc.getId() + " " + idx,
                            ClickEvent.Action.SUGGEST_COMMAND, "Remove listing #" + idx + " from '" + npc.getId() + "'"));
            ctx.getSource().sendSuccess(() -> line, false);
        }
        if (listings.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.none_add_one_via_storynpcs_npc_trade", npc.getId()), false);
        }
        return listings.size();
    }

    private static int addTrade(CommandContext<CommandSourceStack> ctx, int maxUses) {
        NpcDefinition npc = requireNpc(ctx, "npc_id");
        if (npc == null || failForSharedShop(ctx, npc)) return 0;
        var offerItem = ResourceLocationArgument.getId(ctx, "offer_item");
        var priceItem = ResourceLocationArgument.getId(ctx, "price_item");
        int offerCount = IntegerArgumentType.getInteger(ctx, "offer_count");
        int priceCount = IntegerArgumentType.getInteger(ctx, "price_count");

        if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(offerItem).isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.unknown_offer_item", offerItem));
            return 0;
        }
        if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(priceItem).isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.unknown_price_item", priceItem));
            return 0;
        }

        var listing = new com.storynpcs.domain.role.trader.TradeListing(
                offerItem.toString(), offerCount, priceItem.toString(), priceCount);
        listing.setMaxUses(maxUses);
        var result = mutateNpc(ctx, mod(ctx).getApplicationService(), npc.getId(), updated -> {
            var trader = updated.getTrader();
            if (trader == null) {
                trader = new com.storynpcs.domain.role.trader.TraderRole();
                updated.setTrader(trader);
            }
            trader.addListing(listing);
        });
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.added_trade_to_npc_persisted_to",
                    npc.getId(), com.storynpcs.domain.role.trader.TradeSummaries.describe(listing)), true);
        return 1;
    }

    private static int removeTrade(CommandContext<CommandSourceStack> ctx) {
        NpcDefinition npc = requireNpc(ctx, "npc_id");
        if (npc == null || failForSharedShop(ctx, npc)) return 0;
        int index = IntegerArgumentType.getInteger(ctx, "index");
        var trader = npc.getTrader();
        if (trader == null || trader.getListings().isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_has_no_trade_listings", npc.getId()));
            return 0;
        }
        var listings = trader.getListings();
        if (index > listings.size()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_only_has_listing_s_index", npc.getId(), listings.size(), index));
            return 0;
        }
        var removed = listings.get(index - 1);
        var result = mutateNpc(ctx, mod(ctx).getApplicationService(), npc.getId(), updated ->
                updated.getTrader().removeListing(index - 1));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.removed_listing_from_npc_persisted_to",
                    index, com.storynpcs.domain.role.trader.TradeSummaries.describe(removed), npc.getId()), true);
        return 1;
    }

    private static int enableBanker(CommandContext<CommandSourceStack> ctx, String bankName) {
        NpcDefinition npc = requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        if (npc.getBanker() != null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_is_already_a_banker_use",
                    npc.getId(), npc.getBanker().getBankName()));
            return 0;
        }
        var banker = bankName != null
                ? new com.storynpcs.domain.role.banker.BankerRole(bankName)
                : new com.storynpcs.domain.role.banker.BankerRole();
        var result = mutateNpc(ctx, mod(ctx).getApplicationService(), npc.getId(), updated ->
                updated.setBanker(banker));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(formatBankerEnabledReceipt(npc.getId(), banker)), true);
        return 1;
    }

    static String formatBankerEnabledReceipt(
            NamespacedId npcId, com.storynpcs.domain.role.banker.BankerRole banker) {
        return String.format(
                "[StoryNPCs] NPC '%s' is now a banker ('%s', %d max tabs). Players open the vault by right-clicking the NPC (when it has no dialogue).",
                npcId, banker.getBankName(), banker.getMaxTabs());
    }

    private static int disableBanker(CommandContext<CommandSourceStack> ctx) {
        NpcDefinition npc = requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        if (npc.getBanker() == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_is_not_a_banker", npc.getId()));
            return 0;
        }
        var removed = npc.getBanker();
        var result = mutateNpc(ctx, mod(ctx).getApplicationService(), npc.getId(), updated -> updated.setBanker(null));
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.removed_banker_role_from_npc_persisted", removed.getBankName(), npc.getId()), true);
        return 1;
    }

    private static int shareBankAccess(CommandContext<CommandSourceStack> ctx, String membersRaw) {
        try {
            ServerPlayer owner = EntityArgument.getPlayer(ctx, "owner");
            String policyRaw = StringArgumentType.getString(ctx, "policy").toUpperCase(Locale.ROOT);
            com.storynpcs.domain.role.banker.BankVault.AccessPolicy policy;
            try {
                policy = com.storynpcs.domain.role.banker.BankVault.AccessPolicy.valueOf(policyRaw);
            } catch (IllegalArgumentException invalid) {
                ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.invalid_access_policy_expected_private_or", policyRaw));
                return 0;
            }
            java.util.Set<UUID> members = new java.util.LinkedHashSet<>();
            if (membersRaw != null && !membersRaw.isBlank()) {
                for (String token : membersRaw.trim().split("[,\\s]+")) {
                    if (token.isBlank()) continue;
                    try {
                        members.add(UUID.fromString(token));
                    } catch (IllegalArgumentException invalid) {
                        ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.invalid_member_uuid", token));
                        return 0;
                    }
                }
            }
            var mod = mod(ctx);
            var bankRepo = mod.getBankRepository();
            if (bankRepo == null) {
                ctx.getSource().sendFailure(Component.translatable("command.storynpcs.banking_is_unavailable_right_now"));
                return 0;
            }
            long revision = bankRepo.getOrCreate(owner.getUUID()).getRevision();
            UUID actorUuid = ctx.getSource().getEntity() instanceof ServerPlayer actor
                    ? actor.getUUID() : null;
            var request = new com.storynpcs.service.BankAccessMutationRequest(
                    "command", actorUuid, owner.getUUID(), policy, members,
                    revision, UUID.randomUUID(), Right.PLAYERS.has(ctx.getSource()) ? 2 : 0);
            var result = mod.getApplicationService().configureBankAccess(request, bankRepo);
            if (result.hasErrors() || !result.applied()) {
                ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.vault_sharing_update_rejected", result.formatReport()));
                return 0;
            }
            String memberText = policy == com.storynpcs.domain.role.banker.BankVault.AccessPolicy.SHARED
                    ? " - members: " + (members.isEmpty() ? "(none)" : members.size() + " listed")
                    : "";
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.vault_of_set_to",
                    owner.getScoreboardName(), policy, memberText), true);
            return 1;
        } catch (Exception e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.failed_to_update_vault_sharing", e.getMessage()));
            return 0;
        }
    }

    // ── P9-2/#84 script host commands ────────────────────────────────────────

    private static boolean areScriptsOff(CommandContext<CommandSourceStack> ctx) {
        var setting = com.storynpcs.config.ServerSettings.SCRIPT_ENABLED;
        if (setting.get()) return false;
        ctx.getSource().sendFailure(PlayerText.of("command.storynpcs.scripts_are_off",
                "/storynpcs config set " + setting.name() + " true"));
        return true;
    }

    private static int listScripts(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.mod_not_initialized"));
            return 0;
        }
        if (areScriptsOff(ctx)) return 0;
        var statuses = mod.getScriptRuntime().statuses();
        if (statuses.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable("command.storynpcs.no_scripts_registered"), false);
            return 1;
        }
        StringBuilder sb = new StringBuilder("§a[StoryNPCs] Registered scripts (").append(statuses.size()).append("):");
        for (var entry : statuses.entrySet()) {
            sb.append("\n  §f").append(entry.getKey())
                    .append(" §7- ").append(entry.getValue() == null ? "unknown" : entry.getValue());
        }
        ctx.getSource().sendSuccess(() -> Component.literal(sb.toString()), false);
        return 1;
    }

    private static int scriptInfo(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.mod_not_initialized"));
            return 0;
        }
        var id = NamespacedId.of(ResourceLocationArgument.getId(ctx, "script_id").toString());
        var definition = mod.getRegistry().getScript(id).orElse(null);
        if (definition == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.script_not_found", id));
            return 0;
        }
        var handle = mod.getScriptRuntime().handleOf(id.toString());
        String status = definition.isEnabled()
                ? (handle != null ? handle.status().name()
                        : com.storynpcs.config.ServerSettings.SCRIPT_ENABLED.get() ? "unregistered"
                        : "all scripts are turned off (script.enabled)")
                : "disabled";
        String info = "§a[StoryNPCs] Script " + id + "\n"
                + "  §7version: §f" + definition.getVersion()
                + " §7enabled: §f" + definition.isEnabled()
                + " §7status: §f" + status + "\n"
                + "  §7hooks: §f" + (definition.getHooks().isEmpty() ? "(none)" : definition.getHooks()) + "\n"
                + "  §7capabilities: §f" + (definition.getCapabilities().isEmpty()
                        ? "(none)" : definition.getCapabilities());
        ctx.getSource().sendSuccess(() -> Component.literal(info), false);
        return 1;
    }

    private static int reloadScripts(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.mod_not_initialized"));
            return 0;
        }
        if (areScriptsOff(ctx)) return 0;
        int count = mod.getScriptRuntime().reload(mod.getRegistry().getAllScripts());
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.scripts_reloaded_enabled", count), true);
        return 1;
    }

    private static int triggerScript(CommandContext<CommandSourceStack> ctx, String args) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.mod_not_initialized"));
            return 0;
        }
        if (areScriptsOff(ctx)) return 0;
        var id = NamespacedId.of(ResourceLocationArgument.getId(ctx, "script_id").toString());
        var hook = com.storynpcs.script.ScriptHook.fromName(
                StringArgumentType.getString(ctx, "hook"));
        if (hook == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.unknown_hook_expected_one_of",
                    java.util.Arrays.stream(com.storynpcs.script.ScriptHook.values())
                                    .map(com.storynpcs.script.ScriptHook::jsName).toList()));
            return 0;
        }
        if (mod.getRegistry().getScript(id).isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.script_not_found", id));
            return 0;
        }
        var source = ctx.getSource();
        var player = source.getEntity() instanceof ServerPlayer p ? p : null;
        // "/execute as <npc> run storynpcs script trigger ..." lets the script act through that NPC.
        var npc = source.getEntity() instanceof StoryNpcEntity n ? n : null;
        var outcome = mod.getScriptRuntime().dispatchScript(id.toString(), hook,
                com.storynpcs.script.ScriptRuntime.triggerContext(hook,
                        npc == null ? null : npc.getDefinitionId(), npc == null ? null : npc.getUUID().toString(),
                        player == null ? null : player.getUUID().toString(),
                        player == null ? null : player.getScoreboardName(),
                        source.getLevel().dimension().location().toString(), args));
        if (outcome instanceof com.storynpcs.script.ScriptScheduler.DispatchOutcome.Completed) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.triggered_on", hook.jsName(), id), true);
            return 1;
        }
        // With the text itself: clients of an older 1.3.x, which may join, do not have these two lines.
        if (outcome instanceof com.storynpcs.script.ScriptScheduler.DispatchOutcome.Deferred) {
            ctx.getSource().sendSuccess(() -> Component.translatableWithFallback("command.storynpcs.script_waits",
                    "§e[StoryNPCs] %s on %s runs in a moment: scripts have used up the time of this tick",
                    hook.jsName(), id.toString()), true);
            return 1;
        }
        if (outcome instanceof com.storynpcs.script.ScriptScheduler.DispatchOutcome.OverBudget late
                && late.metric().equals(com.storynpcs.script.ScriptScheduler.ELAPSED_METRIC)) {
            // The time is checked after the run: the script did all its work.
            ctx.getSource().sendSuccess(() -> Component.translatableWithFallback("command.storynpcs.script_ran_late",
                    "§e[StoryNPCs] Triggered %s on %s. It ran, but took longer than the time limit. That is normal for the first run after a server start. A script that is too slow 3 times in a row is stopped",
                    hook.jsName(), id.toString()), true);
            return 1;
        }
        String reason = switch (outcome) {
            case com.storynpcs.script.ScriptScheduler.DispatchOutcome.Skipped s -> s.reason();
            case com.storynpcs.script.ScriptScheduler.DispatchOutcome.OverBudget o -> "over budget: " + o.metric();
            default -> "unknown";
        };
        ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.script_did_not_run", id, reason));
        return 0;
    }

    private static int unquarantineScript(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.mod_not_initialized"));
            return 0;
        }
        var id = NamespacedId.of(ResourceLocationArgument.getId(ctx, "script_id").toString());
        if (!mod.getScriptRuntime().unquarantine(id.toString())) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.script_is_not_quarantined_or_not", id));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.script_unquarantined", id), true);
        return 1;
    }

    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestScriptHooks(
            CommandContext<CommandSourceStack> ctx,
            com.mojang.brigadier.suggestion.SuggestionsBuilder sb) {
        for (var hook : com.storynpcs.script.ScriptHook.values()) {
            sb.suggest(hook.jsName());
        }
        return sb.buildFuture();
    }

    static com.storynpcs.service.MutationRequest commandMutationRequest(
            CommandContext<CommandSourceStack> ctx,
            StoryNpcsApplicationService service,
            String family,
            String action,
            NamespacedId targetId) {
        CommandSourceStack source = ctx.getSource();
        String actorType = source.getEntity() instanceof ServerPlayer player
                ? "player:" + player.getUUID()
                : source.getEntity() == null ? "console" : "command";
        String capability = family + ("delete".equals(action) ? ".delete" : ".mutate");
        return new com.storynpcs.service.MutationRequest(
                family + "." + action, actorType, capability, targetId,
                service.currentRevision(family, targetId), java.util.UUID.randomUUID(),
                Right.hasAny(source) ? 2 : 0);
    }

    static com.storynpcs.service.CanonicalMutationResult mutateNpc(
            CommandContext<CommandSourceStack> ctx,
            StoryNpcsApplicationService service,
            NamespacedId id,
            java.util.function.Consumer<NpcDefinition> mutation) {
        return service.mutateNpc(commandMutationRequest(ctx, service, "npc", "mutate", id), mutation);
    }

    private static com.storynpcs.service.CanonicalMutationResult mutateQuest(
            CommandContext<CommandSourceStack> ctx,
            StoryNpcsApplicationService service,
            NamespacedId id,
            java.util.function.Consumer<Quest> mutation) {
        return service.mutateQuest(commandMutationRequest(ctx, service, "quest", "mutate", id), mutation);
    }

    private static com.storynpcs.service.CanonicalMutationResult mutateFaction(
            CommandContext<CommandSourceStack> ctx,
            StoryNpcsApplicationService service,
            NamespacedId id,
            java.util.function.Consumer<Faction> mutation) {
        return service.mutateFaction(commandMutationRequest(ctx, service, "faction", "mutate", id), mutation);
    }

    /** Shared lookup: resolves the npc_id argument to a loaded definition, messaging failures. */
    static NpcDefinition requireNpc(CommandContext<CommandSourceStack> ctx, String argName) {
        NamespacedId id = getNamespacedId(ctx, argName);
        StoryNpcs mod = mod(ctx);
        var npcOpt = mod.getRegistry().getNpc(id);
        if (npcOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found_2", id));
            return null;
        }
        return npcOpt.get();
    }

    /** Builds the parsed condition from the bound literal + args, or null for 'always'. */
    private static com.storynpcs.domain.rule.condition.RuleCondition buildRuleCondition(
            CommandContext<CommandSourceStack> ctx, String cond, String condOp) throws CommandSyntaxException {
        switch (cond) {
            case "always" -> { return null; }
            case "actor_is_player" -> { return new com.storynpcs.domain.rule.condition.ActorIsPlayerCondition(true); }
            case "faction_standing" -> {
                NamespacedId faction = getNamespacedId(ctx, "c_faction");
                String raw = StringArgumentType.getString(ctx, "c_standing");
                com.storynpcs.domain.rule.condition.FactionStandingCondition.Standing standing;
                try {
                    standing = com.storynpcs.domain.rule.condition.FactionStandingCondition.Standing
                            .valueOf(raw.trim().toUpperCase());
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("Unknown standing '" + raw + "' - use hostile, neutral or friendly.");
                }
                return new com.storynpcs.domain.rule.condition.FactionStandingCondition(faction, standing);
            }
            case "health_percent" -> {
                var op = "gt".equals(condOp)
                        ? com.storynpcs.domain.rule.condition.HealthPercentCondition.Operator.GREATER_THAN
                        : com.storynpcs.domain.rule.condition.HealthPercentCondition.Operator.LESS_THAN_OR_EQUAL;
                return new com.storynpcs.domain.rule.condition.HealthPercentCondition(
                        op, com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "c_threshold"));
            }
            case "strike_count" -> {
                var op = "gt".equals(condOp)
                        ? com.storynpcs.domain.rule.condition.StrikeCountCondition.Operator.GREATER_THAN
                        : com.storynpcs.domain.rule.condition.StrikeCountCondition.Operator.LESS_THAN_OR_EQUAL;
                return new com.storynpcs.domain.rule.condition.StrikeCountCondition(
                        op, IntegerArgumentType.getInteger(ctx, "c_threshold"));
            }
            default -> throw new IllegalArgumentException("Unknown condition type '" + cond + "'.");
        }
    }

    /** Builds the parsed action from the bound literal + args. */
    private static com.storynpcs.domain.rule.action.RuleAction buildRuleAction(
            CommandContext<CommandSourceStack> ctx, String act) throws CommandSyntaxException {
        switch (act) {
            case "send_message":
                return new com.storynpcs.domain.rule.action.SendMessageAction(
                        StringArgumentType.getString(ctx, "text"));
            case "add_threat":
                return new com.storynpcs.domain.rule.action.AddThreatAction(optDouble(ctx, "amount", 100.0));
            case "shout_alert":
                return new com.storynpcs.domain.rule.action.ShoutAlertAction(
                        com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "radius"),
                        StringArgumentType.getString(ctx, "message"));
            case "yield_combat":
                return new com.storynpcs.domain.rule.action.YieldCombatAction(
                        optDouble(ctx, "fraction", 0.50), optString(ctx, "dialogue", "I yield! Well fought."));
            case "change_stance": {
                String raw = StringArgumentType.getString(ctx, "stance");
                try {
                    return new com.storynpcs.domain.rule.action.ChangeStanceAction(
                            com.storynpcs.domain.npc.TacticalStance.valueOf(raw.trim().toUpperCase()));
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("Unknown stance '" + raw
                            + "' - use passive, retaliate_only, defensive, guard or aggressive.");
                }
            }
            case "adjust_faction":
                return new com.storynpcs.domain.rule.action.AdjustFactionAction(
                        getNamespacedId(ctx, "faction_id"), IntegerArgumentType.getInteger(ctx, "delta"));
            default:
                throw new IllegalArgumentException("Unknown action type '" + act + "'.");
        }
    }

    private static double optDouble(CommandContext<CommandSourceStack> ctx, String name, double def) {
        try {
            return com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, name);
        } catch (IllegalArgumentException e) {
            return def;
        }
    }

    private static String optString(CommandContext<CommandSourceStack> ctx, String name, String def) {
        try {
            return StringArgumentType.getString(ctx, name);
        } catch (IllegalArgumentException e) {
            return def;
        }
    }

    /** Lowest unused rule_N id on the NPC. */
    private static String nextRuleId(NpcDefinition npc) {
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (var r : npc.getRules()) {
            if (r.getId() != null) ids.add(r.getId());
        }
        int n = 1;
        while (ids.contains("rule_" + n)) n++;
        return "rule_" + n;
    }

    private static String describeRuleConditions(com.storynpcs.domain.rule.BehaviorRule rule) {
        return com.storynpcs.editor.RuleSummaries.describeConditions(rule);
    }

    private static String describeRuleActions(com.storynpcs.domain.rule.BehaviorRule rule) {
        return com.storynpcs.editor.RuleSummaries.describeActions(rule);
    }

    // Faction Handlers
    private static int listFactions(CommandContext<CommandSourceStack> ctx) {
        DefinitionRegistry reg = mod(ctx).getRegistry();
        Collection<Faction> factions = reg.getAllFactions();
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.factions_loaded", factions.size()), false);
        for (Faction f : factions) {
            MutableComponent line = clickable(
                    String.format(" - %s: '%s' (Default: %d, Hostile: <%d, Friendly: >=%d)",
                            f.getId(), f.getName(), f.getDefaultPoints(), f.getHostileThreshold(), f.getFriendlyThreshold()),
                    "/storynpcs faction info " + f.getId(), ClickEvent.Action.RUN_COMMAND,
                    "Click to view faction " + f.getId() + " details and actions");
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return factions.size();
    }

    private static int infoFaction(CommandContext<CommandSourceStack> ctx) {
        NamespacedId id = getNamespacedId(ctx, "faction_id");
        DefinitionRegistry reg = mod(ctx).getRegistry();
        var fOpt = reg.getFaction(id);
        if (fOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.faction_not_found_2", id));
            return 0;
        }
        Faction f = fOpt.get();
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.faction", f.getId(), f.getName()), false);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.default_points", f.getDefaultPoints()), false);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.standing_thresholds_hostile_neutral_friendly",
                    f.getHostileThreshold(), f.getHostileThreshold(), f.getFriendlyThreshold() - 1, f.getFriendlyThreshold()), false);
        if (Right.FACTIONS.has(ctx.getSource())) {
            MutableComponent actions = Component.literal(" §7[ ")
                    .append(clickable("§bSet Points", "/storynpcs faction set " + id + " ",
                            ClickEvent.Action.SUGGEST_COMMAND, "Set points for faction '" + id + "'"))
                    .append(Component.literal(" §7| "))
                    .append(clickable("§a+100 Rep", "/storynpcs faction adjust " + id + " 100",
                            ClickEvent.Action.SUGGEST_COMMAND, "Add 100 reputation with '" + id + "'"))
                    .append(Component.literal(" §7| "))
                    .append(clickable("§c-100 Rep", "/storynpcs faction adjust " + id + " -100",
                            ClickEvent.Action.SUGGEST_COMMAND, "Subtract 100 reputation with '" + id + "'"))
                    .append(Component.literal(" §7]"));
            ctx.getSource().sendSuccess(() -> actions, false);
        }
        return 1;
    }

    private static int setFaction(CommandContext<CommandSourceStack> ctx, ServerPlayer targetPlayer) {
        ServerPlayer player = targetPlayer;
        if (player == null) {
            if (ctx.getSource().getEntity() instanceof ServerPlayer sp) {
                player = sp;
            } else {
                ctx.getSource().sendFailure(Component.translatable("command.storynpcs.player_must_be_specified_when_executed"));
                return 0;
            }
        }
        NamespacedId id = getNamespacedId(ctx, "faction_id");
        int points = IntegerArgumentType.getInteger(ctx, "points");
        try {
            var service = mod(ctx).getApplicationService();
            UUID actorUuid = ctx.getSource().getEntity() instanceof ServerPlayer actor
                    ? actor.getUUID() : null;
            var request = new com.storynpcs.service.FactionProgressionMutationRequest(
                    "command", actorUuid, player.getUUID(), id,
                    com.storynpcs.service.FactionProgressionMutationRequest.Action.SET, points,
                    service.currentFactionProgressionRevision(player.getUUID()), UUID.randomUUID(),
                    Right.PLAYERS.has(ctx.getSource()) ? 2 : 0);
            var result = service.mutateFactionProgression(request);
            if (result.hasErrors() || !result.applied()) {
                ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.failed_to_set_faction_points", result.formatReport()));
                return 0;
            }
            ServerPlayer finalPlayer = player;
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.set_faction_points_to_for",
                    id, points, finalPlayer.getScoreboardName()), true);
            return 1;
        } catch (Exception e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.failed_to_set_faction_points", e.getMessage()));
            return 0;
        }
    }

    private static int adjustFaction(CommandContext<CommandSourceStack> ctx, ServerPlayer targetPlayer) {
        ServerPlayer player = targetPlayer;
        if (player == null) {
            if (ctx.getSource().getEntity() instanceof ServerPlayer sp) {
                player = sp;
            } else {
                ctx.getSource().sendFailure(Component.translatable("command.storynpcs.player_must_be_specified_when_executed"));
                return 0;
            }
        }
        NamespacedId id = getNamespacedId(ctx, "faction_id");
        int delta = IntegerArgumentType.getInteger(ctx, "delta");
        try {
            var service = mod(ctx).getApplicationService();
            UUID actorUuid = ctx.getSource().getEntity() instanceof ServerPlayer actor
                    ? actor.getUUID() : null;
            var request = new com.storynpcs.service.FactionProgressionMutationRequest(
                    "command", actorUuid, player.getUUID(), id,
                    com.storynpcs.service.FactionProgressionMutationRequest.Action.ADJUST, delta,
                    service.currentFactionProgressionRevision(player.getUUID()), UUID.randomUUID(),
                    Right.PLAYERS.has(ctx.getSource()) ? 2 : 0);
            var result = service.mutateFactionProgression(request);
            if (result.hasErrors() || !result.applied()) {
                ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.failed_to_adjust_faction_points", result.formatReport()));
                return 0;
            }
            ServerPlayer finalPlayer = player;
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.adjusted_faction_points_by_d_for", id,
                    (delta > 0 ? "+" : "") + delta, finalPlayer.getScoreboardName()), true);
            return 1;
        } catch (Exception e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.failed_to_adjust_faction_points", e.getMessage()));
            return 0;
        }
    }

    private static int setFollowerFormationCmd(CommandContext<CommandSourceStack> ctx, int slot, double spacing) {
        CommandSourceStack source = ctx.getSource();
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.translatable("command.storynpcs.command_must_be_executed_by_a"));
            return 0;
        }

        String formationStr = StringArgumentType.getString(ctx, "formation");
        FormationType type = FormationType.fromString(formationStr);

        int updated = 0;
        var entities = player.serverLevel().getEntitiesOfClass(
                StoryNpcEntity.class,
                player.getBoundingBox().inflate(64.0),
                npc -> npc.getFollowerRole() != null && npc.getFollowerRole().isOwnedBy(player.getUUID())
        );

        var appService = mod(ctx).getApplicationService();
        if (appService == null) {
            source.sendFailure(Component.translatable("command.storynpcs.canonical_application_service_is_unavailable"));
            return 0;
        }
        int entityIdx = 0;
        for (StoryNpcEntity npc : entities) {
            FollowerRole role = npc.getFollowerRole();
            int finalSlot = slot < 0 ? -1 : (slot + entityIdx);
            var formationResult = appService.mutateFollowerState(
                    com.storynpcs.service.FollowerStateMutationRequest.setFormation(
                            "command", player.getUUID(), player.getUUID(),
                            NamespacedId.of(npc.getDefinitionId()), type, finalSlot, spacing, UUID.randomUUID()),
                    role);
            if (formationResult.applied()) updated++;
            entityIdx++;
        }

        final int count = updated;
        source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.updated_followers_to_formation_slot_spacing",
                    count, type.name(), (slot < 0 ? "auto" : slot), spacing), false);
        return updated;
    }

    private static int setFollowerStateCmd(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.translatable("command.storynpcs.command_must_be_executed_by_a"));
            return 0;
        }

        String stateStr = StringArgumentType.getString(ctx, "state").toUpperCase();
        FollowerRole.State state;
        try {
            state = FollowerRole.State.valueOf(stateStr);
        } catch (IllegalArgumentException e) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.invalid_state_valid_states_following_staying", stateStr));
            return 0;
        }

        int updated = 0;
        var entities = player.serverLevel().getEntitiesOfClass(
                StoryNpcEntity.class,
                player.getBoundingBox().inflate(64.0),
                npc -> npc.getFollowerRole() != null && npc.getFollowerRole().isOwnedBy(player.getUUID())
        );

        var appService = mod(ctx).getApplicationService();
        if (appService == null) {
            source.sendFailure(Component.translatable("command.storynpcs.canonical_application_service_is_unavailable"));
            return 0;
        }
        for (StoryNpcEntity npc : entities) {
            FollowerRole role = npc.getFollowerRole();
            var stateResult = appService.mutateFollowerState(
                    com.storynpcs.service.FollowerStateMutationRequest.setState(
                            "command", player.getUUID(), player.getUUID(),
                            NamespacedId.of(npc.getDefinitionId()), state, UUID.randomUUID()),
                    role);
            if (stateResult.applied()) updated++;
        }

        final int count = updated;
        source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.updated_followers_to_state", count, state.name()), false);
        return updated;
    }

    private static int despawnNpc(CommandContext<CommandSourceStack> ctx, ResourceLocation targetNpcId, double radius) {
        CommandSourceStack source = ctx.getSource();
        Vec3 origin = source.getPosition();
        AABB box = new AABB(
                origin.x - radius, source.getLevel().getMinBuildHeight(), origin.z - radius,
                origin.x + radius, source.getLevel().getMaxBuildHeight(), origin.z + radius
        );
        List<StoryNpcEntity> entities = source.getLevel().getEntitiesOfClass(StoryNpcEntity.class, box);
        int count = 0;
        for (StoryNpcEntity entity : entities) {
            if (targetNpcId == null || targetNpcId.toString().equals(entity.getDefinitionId())) {
                entity.discard();
                count++;
            }
        }
        final int removedCount = count;
        String targetName = targetNpcId != null ? targetNpcId.toString() : "all";
        source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.despawned_in_world_entity_ies_within",
                    removedCount, targetName, String.format("%.0f", radius)), true);
        return removedCount;
    }

    private enum PathOp { ADD, MOVE, DELETE, MODE, CLEAR }

    /** P8-2 teleporter-tool command mapping: move a live NPC to a position. */
    /** Opens the editor without the wand, also for an NPC that is not placed anywhere. */
    private static int editNpc(CommandContext<CommandSourceStack> ctx)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        NpcDefinition npc = requireNpc(ctx, "npc_id");
        if (npc == null) return 0;
        com.storynpcs.network.EditorOpener.openNpc(player, mod(ctx), npc, false);
        return 1;
    }

    private static int teleportNpc(CommandContext<CommandSourceStack> ctx, ResourceLocation targetNpcId,
                                   net.minecraft.core.BlockPos pos) {
        CommandSourceStack source = ctx.getSource();
        var level = source.getLevel();
        List<StoryNpcEntity> entities = level.getEntitiesOfClass(StoryNpcEntity.class,
                new AABB(
                        source.getPosition().x - 512, level.getMinBuildHeight(), source.getPosition().z - 512,
                        source.getPosition().x + 512, level.getMaxBuildHeight(), source.getPosition().z + 512),
                npc -> targetNpcId.toString().equals(npc.getDefinitionId()) && npc.isAlive());
        if (entities.isEmpty()) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.no_live_entity_found_within_512", targetNpcId));
            return 0;
        }
        StoryNpcs mod = mod(ctx);
        var actorUuid = source.getEntity() instanceof ServerPlayer player ? player.getUUID() : null;
        for (StoryNpcEntity npc : entities) {
            npc.teleportTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            npc.getNavigation().stop();
            if (mod != null && actorUuid != null && source.getEntity() instanceof ServerPlayer sp) {
                com.storynpcs.item.CreatorToolAudit.publish(mod, sp, "teleporter", "teleport",
                        npc.getName().getString(), "applied");
            }
        }
        source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.teleported_entity_ies_to",
                    entities.size(), targetNpcId, pos.getX(), pos.getY(), pos.getZ()), true);
        return entities.size();
    }

    /** P8-2 path diagnostics: mode, waypoint count, and coordinates for an NPC. */
    private static int pathList(CommandContext<CommandSourceStack> ctx, ResourceLocation targetNpcId) {
        NpcDefinition def = requireNpc(ctx, "npc_id");
        if (def == null) {
            return 0;
        }
        var path = def.getAi() != null ? def.getAi().getWaypointPath() : null;
        if (path == null || path.size() == 0) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.has_no_waypoints", targetNpcId), false);
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.path_mode_waypoints",
                    targetNpcId, path.getMode(), path.size(), com.storynpcs.domain.ai.WaypointPath.MAX_WAYPOINTS), false);
        for (int i = 0; i < path.size(); i++) {
            var wp = path.getWaypoint(i);
            int idx = i;
            ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                    "  §7#%d: (%.1f, %.1f, %.1f)", idx, wp.x(), wp.y(), wp.z())), false);
        }
        return path.size();
    }

    /** P8-2 canonical path editing: add/move/delete/mode/clear via npc.mutate. */
    private static int pathMutate(CommandContext<CommandSourceStack> ctx, ResourceLocation targetNpcId,
                                  net.minecraft.core.BlockPos pos, PathOp op, int index, String mode) {
        NpcDefinition def = requireNpc(ctx, "npc_id");
        if (def == null) {
            return 0;
        }
        NamespacedId id = NamespacedId.of(targetNpcId.toString());
        StoryNpcs mod = mod(ctx);
        var service = mod.getApplicationService();
        var path = def.getAi() != null ? def.getAi().getWaypointPath() : null;
        // Pre-validate so a rejected op never writes a no-op revision bump.
        String rejection = switch (op) {
            case ADD -> path != null && path.size() >= com.storynpcs.domain.ai.WaypointPath.MAX_WAYPOINTS
                    ? String.format("path is full (%d/%d)",
                            com.storynpcs.domain.ai.WaypointPath.MAX_WAYPOINTS,
                            com.storynpcs.domain.ai.WaypointPath.MAX_WAYPOINTS) : null;
            case MOVE, DELETE -> path == null || index < 0 || index >= path.size()
                    ? "no waypoint at index " + index : null;
            case MODE -> parsePatrolMode(mode) == null
                    ? "invalid mode '" + mode + "' (loop|ping_pong|once)" : null;
            case CLEAR -> null;
        };
        if (rejection != null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.path_rejected_for", op.name().toLowerCase(), id, rejection));
            return 0;
        }
        var result = mutateNpc(ctx, service, id, d -> {
            if (d.getAi() == null) {
                d.setAi(new com.storynpcs.domain.npc.NpcAi());
            }
            var p = d.getAi().getWaypointPath();
            switch (op) {
                case ADD -> {
                    p.addWaypoint(new com.storynpcs.domain.ai.Waypoint(
                            pos.getX(), pos.getY(), pos.getZ()));
                    d.getAi().setMovementType(com.storynpcs.domain.npc.NpcAi.MovementType.PATHING);
                }
                case MOVE -> p.moveWaypoint(index, new com.storynpcs.domain.ai.Waypoint(
                        pos.getX(), pos.getY(), pos.getZ()));
                case DELETE -> p.removeWaypoint(index);
                case MODE -> p.setMode(parsePatrolMode(mode));
                case CLEAR -> p.setWaypoints(new java.util.ArrayList<>());
            }
        });
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.failed_to_persist_path_for", id, result.formatReport(2)));
            return 0;
        }
        refreshLiveNpcs(ctx, id);
        if (ctx.getSource().getEntity() instanceof ServerPlayer sp) {
            com.storynpcs.item.CreatorToolAudit.publish(mod, sp, "path",
                    "waypoint." + op.name().toLowerCase(), id.toString(), "applied");
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.path_applied_to", op.name().toLowerCase(), id), true);
        return 1;
    }

    private static com.storynpcs.domain.ai.WaypointPath.PatrolMode parsePatrolMode(String value) {
        if (value == null) {
            return null;
        }
        return switch (value.toLowerCase(java.util.Locale.ROOT)) {
            case "loop" -> com.storynpcs.domain.ai.WaypointPath.PatrolMode.LOOP;
            case "ping_pong" -> com.storynpcs.domain.ai.WaypointPath.PatrolMode.PING_PONG;
            case "once" -> com.storynpcs.domain.ai.WaypointPath.PatrolMode.ONCE;
            default -> null;
        };
    }

    /** Re-applies a definition to every live entity after a canonical path mutation. */
    private static void refreshLiveNpcs(CommandContext<CommandSourceStack> ctx, NamespacedId id) {
        var server = ctx.getSource().getServer();
        if (server == null) {
            return;
        }
        for (net.minecraft.server.level.ServerLevel sl : server.getAllLevels()) {
            for (net.minecraft.world.entity.Entity entity : sl.getAllEntities()) {
                if (entity instanceof StoryNpcEntity sne && id.toString().equals(sne.getDefinitionId())) {
                    sne.applyDefinition();
                }
            }
        }
    }

    private static int recallFollowers(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.translatable("command.storynpcs.only_players_can_recall_followers"));
            return 0;
        }
        List<StoryNpcEntity> followers = player.serverLevel().getEntitiesOfClass(
                StoryNpcEntity.class,
                player.getBoundingBox().inflate(256.0),
                npc -> npc.getFollowerRole() != null && npc.getFollowerRole().isOwnedBy(player.getUUID())
        );
        int count = 0;
        float playerYaw = player.getYRot();
        for (int i = 0; i < followers.size(); i++) {
            StoryNpcEntity follower = followers.get(i);
            FollowerRole role = follower.getFollowerRole();
            FormationType formation = (role != null && role.getFormation() != null) ? role.getFormation() : FormationType.COLUMN;
            int slot = (role != null && role.getFormationSlot() >= 0) ? role.getFormationSlot() : i;
            double spacing = (role != null && role.getFormationSpacing() > 0) ? role.getFormationSpacing() : 2.0;

            var offset = com.storynpcs.domain.role.follower.FormationCalculator.computeOffset(formation, slot, spacing);
            var targetPos = com.storynpcs.domain.role.follower.FormationCalculator.toWorldCoordinates(
                    player.getX(), player.getY(), player.getZ(), playerYaw, offset
            );

            follower.teleportTo(targetPos.x(), targetPos.y(), targetPos.z());
            follower.getNavigation().stop();
            count++;
        }
        final int recalled = count;
        if (recalled == 0) {
            player.sendSystemMessage(Component.translatable("command.storynpcs.recalled_0_followers_followers_must_be"));
        } else {
            player.sendSystemMessage(Component.translatableEscape("command.storynpcs.recalled_follower_s_to_your_position", recalled));
        }
        return recalled;
    }

    /**
     * /storynpcs me — zero-arg self-service status: active quests with n/m objective
     * progress and faction standings. Saves players from asking an admin (or never
     * knowing their progress at all). The [player] variant lets ops inspect anyone.
     */
    private static int showStatus(CommandContext<CommandSourceStack> ctx, ServerPlayer target) {
        CommandSourceStack source = ctx.getSource();
        ServerPlayer player = target;
        if (player == null) {
            if (source.getEntity() instanceof ServerPlayer sp) {
                player = sp;
            } else {
                source.sendFailure(Component.translatable("command.storynpcs.specify_a_player_when_run_from"));
                return 0;
            }
        }

        StoryNpcs mod = mod(ctx);
        var repo = mod != null ? mod.getProgressionRepository() : null;
        if (repo == null) {
            source.sendFailure(Component.translatable("command.storynpcs.progression_store_is_not_available"));
            return 0;
        }
        PlayerProgression prog = repo.getOrCreate(player.getUUID());
        DefinitionRegistry reg = mod.getRegistry();

        boolean self = source.getEntity() == player;
        String header = self ? "§6--- Your StoryNPCs Status ---"
                : "§6--- StoryNPCs Status: " + player.getScoreboardName() + " ---";
        source.sendSuccess(() -> Component.literal(header), false);

        // Quests — active states with per-objective n/m progress; completed summarized
        int active = 0;
        int completed = 0;
        var tracker = mod.getQuestWorldTracker();
        List<String> questLines = new java.util.ArrayList<>();
        for (var entry : new java.util.TreeMap<>(prog.getQuests()).entrySet()) {
            QuestProgressState state = entry.getValue();
            if (state.getStatus() == QuestProgressState.Status.COMPLETED) {
                completed++;
                continue;
            }
            if (state.getStatus() != QuestProgressState.Status.IN_PROGRESS) {
                continue;
            }
            active++;
            StringBuilder sb = new StringBuilder(" §a• ");
            var questOpt = reg != null ? reg.getQuest(entry.getKey()) : java.util.Optional.<Quest>empty();
            if (questOpt.isPresent()) {
                Quest q = questOpt.get();
                sb.append(q.getTitle() != null && !q.getTitle().isBlank() ? q.getTitle() : entry.getKey().toString());
                for (QuestObjective obj : q.getObjectives()) {
                    sb.append(String.format(" §7[%s %d/%d]",
                            obj.getTarget(), tracker == null ? state.getCount(obj.getId())
                                    : tracker.countFor(player, q, state, obj), obj.getRequiredCount()));
                }
            } else {
                sb.append(entry.getKey()).append(" §7(definition removed)");
            }
            questLines.add(sb.toString());
        }
        final int fActive = active;
        final int fCompleted = completed + prog.getPastBoardTasks(); // done tasks a board has dropped since
        source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.quests_active_completed", fActive, fCompleted), false);
        for (String line : questLines) {
            source.sendSuccess(() -> Component.literal(line), false);
        }
        if (questLines.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("command.storynpcs.no_quests_in_progress_talk_to"), false);
        }

        // Factions — every registered faction with the player's points + standing color
        var factions = reg != null ? reg.getAllFactions() : java.util.List.<Faction>of();
        if (!factions.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("command.storynpcs.factions"), false);
            for (Faction f : factions) {
                int pts = prog.getFactionScore(f.getId(), f.getDefaultPoints());
                var standing = f.getStandingForPoints(pts);
                String color = switch (standing) {
                    case FRIENDLY -> "§a";
                    case HOSTILE -> "§c";
                    default -> "§e";
                };
                String line = String.format(" %s%s §7- %d pts (%s)", color, f.getName(), pts, standing.name());
                source.sendSuccess(() -> Component.literal(line), false);
            }
        }
        return 1;
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> reportCommand() {
        return Commands.literal("report")
                .requires(StoryNpcsCommands::mayReport)
                .executes(ctx -> betaReport(ctx, null))
                .then(Commands.argument("note", StringArgumentType.greedyString())
                        .executes(ctx -> betaReport(ctx, StringArgumentType.getString(ctx, "note"))));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> feedbackCommand() {
        return Commands.literal("feedback")
                .requires(StoryNpcsCommands::mayReport)
                .executes(StoryNpcsCommands::betaInfo)
                .then(Commands.argument("text", StringArgumentType.greedyString())
                        .executes(StoryNpcsCommands::betaFeedback));
    }

    private static boolean mayReport(CommandSourceStack source) {
        return ServerSettings.REPORT_BY_PLAYERS.get() || Right.hasAny(source);
    }

    private static int betaInfo(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        source.sendSuccess(() -> Component.translatable("command.storynpcs.report_help"), false);
        return 1;
    }

    /**
     * {@code /storynpcs report [note]}: gathers everything a bug report
     * needs (versions, loaded content inventory, player context) into one file
     * under {@code world/storynpcs/support/reports/} so players never collect it
     * by hand.
     */
    private static int betaReport(CommandContext<CommandSourceStack> ctx, String note) {
        CommandSourceStack source = ctx.getSource();
        ServerPlayer player = source.getEntity() instanceof ServerPlayer sp ? sp : null;
        String reporter = player != null ? player.getScoreboardName() : source.getTextName();
        java.time.Instant now = java.time.Instant.now();

        String modVersion = net.neoforged.fml.ModList.get()
                .getModContainerById(StoryNpcs.MOD_ID)
                .map(c -> c.getModInfo().getVersion().toString())
                .orElse("dev");
        String loaderVersion = net.neoforged.fml.ModList.get()
                .getModContainerById("neoforge")
                .map(c -> c.getModInfo().getVersion().toString())
                .orElse("unknown");
        String mcVersion = source.getServer().getServerVersion();

        StoryNpcs mod = modOrNull(ctx);
        java.util.Map<String, Integer> counts = new java.util.LinkedHashMap<>();
        DefinitionRegistry reg = mod != null ? mod.getRegistry() : null;
        if (reg != null) {
            counts.put("npcs", reg.getAllNpcs().size());
            counts.put("dialogues", reg.getAllDialogues().size());
            counts.put("quests", reg.getAllQuests().size());
            counts.put("factions", reg.getAllFactions().size());
            counts.put("transport_locations", reg.getAllTransportLocations().size());
            counts.put("regions", reg.getAllRegions().size());
            counts.put("titles", reg.getAllTitles().size());
            counts.put("checks", reg.getAllChecks().size());
            counts.put("boards", reg.getAllBoards().size());
            counts.put("dungeons", reg.getAllDungeons().size());
            counts.put("sites", reg.getAllSites().size());
            counts.put("templates", reg.getAllTemplates().size());
            counts.put("spawner_rules", reg.getAllSpawnerRules().size());
            counts.put("world_tools", reg.getAllWorldTools().size());
            counts.put("recipes", reg.getAllRecipes().size());
            counts.put("scenes", reg.getAllScenes().size());
            counts.put("transforms", reg.getAllTransforms().size());
            counts.put("natural_spawns", reg.getAllNaturalSpawns().size());
            counts.put("gui_layouts", reg.getAllGuiLayouts().size());
            counts.put("scripts", reg.getAllScripts().size());
            counts.put("animations", reg.getAllAnimations().size());
            counts.put("model_presets", reg.getAllModelPresets().size());
        }

        java.util.List<String> playerContext = new java.util.ArrayList<>();
        if (player != null) {
            playerContext.add("position: " + player.blockPosition().toShortString()
                    + " in " + player.level().dimension().location());
            var repo = mod != null ? mod.getProgressionRepository() : null;
            if (repo != null) {
                PlayerProgression prog = repo.getOrCreate(player.getUUID());
                long active = prog.getQuests().values().stream()
                        .filter(q -> q.getStatus() == QuestProgressState.Status.IN_PROGRESS).count();
                long completed = prog.getPastBoardTasks() + prog.getQuests().values().stream()
                        .filter(q -> q.getStatus() == QuestProgressState.Status.COMPLETED).count();
                playerContext.add("quests: " + active + " active, " + completed + " completed");
            }
        }

        Path betaDir = source.getServer()
                .getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .resolve("storynpcs").resolve(com.storynpcs.beta.BetaSupport.BETA_DIR);
        java.util.List<String> problems = null;
        if (mod != null && mod.getRegistry() != null) {
            problems = new java.util.ArrayList<>();
            for (var d : com.storynpcs.yaml.CrossReferenceValidator.validate(mod.getRegistry()).getDiagnostics()) {
                problems.add(d.toString());
            }
        }
        String content = com.storynpcs.beta.BetaSupport.buildReport(
                modVersion, mcVersion, loaderVersion, now, reporter, counts, problems, playerContext, note);
        try {
            Path saved = com.storynpcs.beta.BetaSupport.writeReport(
                    betaDir, com.storynpcs.beta.BetaSupport.reportFileName(now, reporter), content);
            source.sendSuccess(() -> Component.translatable("command.storynpcs.beta_report_saved"), false);
            source.sendSuccess(() -> Component.literal(" §7" + saved), false);
            source.sendSuccess(() -> Component.translatable("command.storynpcs.send_this_file_to_your_server"), false);
            return 1;
        } catch (java.io.IOException e) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.could_not_write_the_beta_report", e.getMessage(), modVersion));
            return 0;
        }
    }

    /**
     * {@code /storynpcs feedback <text>}: one line into
     * {@code world/storynpcs/support/feedback.log}. On write failure the feedback
     * is echoed back in chat so it can be screenshotted, never silently lost.
     */
    private static int betaFeedback(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        String reporter = source.getEntity() instanceof ServerPlayer sp
                ? sp.getScoreboardName() : source.getTextName();
        String line = com.storynpcs.beta.BetaSupport.feedbackLine(java.time.Instant.now(),
                reporter, StringArgumentType.getString(ctx, "text"));
        Path betaDir = source.getServer()
                .getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .resolve("storynpcs").resolve(com.storynpcs.beta.BetaSupport.BETA_DIR);
        try {
            com.storynpcs.beta.BetaSupport.appendFeedback(betaDir, line);
            source.sendSuccess(() -> Component.translatable("command.storynpcs.thank_you_your_feedback_was_recorded"), false);
            return 1;
        } catch (java.io.IOException e) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.could_not_save_feedback_please_screenshot", e.getMessage(), line));
            return 0;
        }
    }

    private static int sendHelp(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        source.sendSuccess(() -> Component.translatable(Right.hasAny(source)
                ? "command.storynpcs.dwurdys_storynpcs_help_storynpcs_quickstart_one" : "command.storynpcs.help_player"), false);
        return 1;
    }

    private static int sendNpcHelp(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        source.sendSuccess(() -> Component.translatable("command.storynpcs.storynpcs_npc_commands_storynpcs_npc_create"), false);
        return 1;
    }

    private static int sendDialogueHelp(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        source.sendSuccess(() -> Component.translatable("command.storynpcs.storynpcs_dialogue_commands_storynpcs_dialogue_create"), false);
        return 1;
    }

    private static int sendQuestHelp(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        source.sendSuccess(() -> Component.translatable("command.storynpcs.storynpcs_quest_commands_storynpcs_quest_list"), false);
        return 1;
    }

    private static int sendFactionHelp(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        source.sendSuccess(() -> Component.translatable("command.storynpcs.storynpcs_faction_commands_storynpcs_faction_list"), false);
        return 1;
    }

    private static int sendFollowerHelp(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        source.sendSuccess(() -> Component.translatable("command.storynpcs.storynpcs_follower_commands_storynpcs_follower_recall"), false);
        return 1;
    }

    // ── P6-3 transport ───────────────────────────────────────────────────────

    private static int listTransports(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        var service = mod != null ? mod.getApplicationService() : null;
        if (service == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        UUID playerUuid = ctx.getSource().getEntity() instanceof ServerPlayer player
                ? player.getUUID() : null;
        var locations = service.listTransports(playerUuid);
        if (locations.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable("command.storynpcs.no_transport_destinations_unlocked_yaml_definitions"), false);
            return 1;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.storynpcs_transports", locations.size()), false);
        for (var loc : locations) {
            final var line = Component.translatableEscape("command.storynpcs.fee",
                    loc.getId(), loc.getName(), String.format("%.0f", loc.getX()), String.format("%.0f", loc.getY()), String.format("%.0f", loc.getZ()), loc.getFee());
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return 1;
    }

    /** Makes a destination of the spot where the command runs; its id comes from the name. */
    private static int addTransport(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        var service = mod != null ? mod.getApplicationService() : null;
        if (service == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        String name = StringArgumentType.getString(ctx, "name").trim();
        String slug = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (slug.isEmpty()) slug = "place";
        NamespacedId id = NamespacedId.of("storynpcs:" + slug);
        for (int n = 2; mod.getRegistry().getTransportLocation(id).isPresent(); n++) {
            id = NamespacedId.of("storynpcs:" + slug + "_" + n);
        }
        var source = ctx.getSource();
        Vec3 pos = source.getPosition();
        var place = new com.storynpcs.domain.transport.TransportLocation(id, name,
                source.getLevel().dimension().location().toString(), pos.x, pos.y, pos.z);
        place.setYaw(source.getRotation().y);
        var result = service.createTransportLocation(
                commandMutationRequest(ctx, service, "transport", "create", id), place);
        if (!result.applied()) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.transport_not_saved", result.formatReport(5)));
            return 0;
        }
        NamespacedId added = id;
        source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.transport_added", name, added), true);
        return 1;
    }

    private static int removeTransport(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        var service = mod != null ? mod.getApplicationService() : null;
        if (service == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var id = NamespacedId.of(ResourceLocationArgument.getId(ctx, "location_id").toString());
        var result = service.deleteTransportLocation(commandMutationRequest(ctx, service, "transport", "delete", id));
        if (!result.applied()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.transport_not_removed", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.transport_removed", id), true);
        return 1;
    }

    private static int transport(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        var service = mod != null ? mod.getApplicationService() : null;
        if (service == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        net.minecraft.server.level.ServerPlayer player;
        try {
            player = ctx.getSource().getPlayerOrException();
        } catch (Exception e) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.only_players_can_use_transport"));
            return 0;
        }
        if (com.storynpcs.network.StoryNpcsNetwork.refusesTravel(player, Right.TRAVEL.has(ctx.getSource()))) return 0;
        var locationId = NamespacedId.of(
                ResourceLocationArgument.getId(ctx, "location_id").toString());
        var result = service.requestTransport(new com.storynpcs.service.PlayerProgressionActionRequest(
                "transport.request", "command", player.getUUID(), player.getUUID(),
                java.util.UUID.randomUUID(), Right.TRAVEL.has(ctx.getSource()) ? 2 : -1),
                locationId);
        if (!result.approved()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.transport_refused", result.detail()));
            return 0;
        }
        MutableComponent msg = Component.literal("Transported to " + result.destinationName())
                .withStyle(net.minecraft.ChatFormatting.GREEN);
        if (result.feeCharged() > 0) {
            var paidIn = mod.getRegistry().getTransportLocation(locationId)
                    .map(com.storynpcs.domain.transport.TransportLocation::getFeeItem)
                    .orElse(com.storynpcs.domain.common.ItemKind.EMERALD);
            msg.append(" (fee: ").append(com.storynpcs.item.Payment.amount(
                    player.registryAccess(), paidIn, result.feeCharged())).append(")");
        }
        ctx.getSource().sendSuccess(() -> msg, true);
        return 1;
    }

    // ── P8-1 templates ───────────────────────────────────────────────────────

    private static int listTemplates(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.mod_not_initialized"));
            return 0;
        }
        var templates = mod.getRegistry().getAllTemplates();
        if (templates.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable("command.storynpcs.no_templates_loaded_yaml_definitions_templates"), false);
            return 1;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.storynpcs_templates", templates.size()), false);
        for (var t : templates) {
            final var line = Component.literal(String.format(" §e%s§r v%d - %s %s",
                    t.getId(), t.getSchemaVersion(), t.getDescription(),
                    t.getTags().isEmpty() ? "" : t.getTags()));
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return 1;
    }

    private static int applyTemplate(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        var service = mod != null ? mod.getApplicationService() : null;
        if (service == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var templateId = NamespacedId.of(
                ResourceLocationArgument.getId(ctx, "template_id").toString());
        var npcId = NamespacedId.of(
                ResourceLocationArgument.getId(ctx, "npc_id").toString());
        var template = mod.getRegistry().getTemplate(templateId).orElse(null);
        if (template == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.template_not_found", templateId));
            return 0;
        }
        // instantiate() deep-copies — the cloned definition never shares state
        // with the template and is persisted through the canonical create path.
        var definition = template.instantiate(npcId);
        var result = service.createNpc(
                commandMutationRequest(ctx, service, "npc", "create", npcId), definition);
        if (!result.applied()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.template_apply_rejected", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.created_npc_from_template", npcId, templateId), true);
        return 1;
    }

    // ── P8-1 spawners ────────────────────────────────────────────────────────

    private static int listSpawners(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.mod_not_initialized"));
            return 0;
        }
        var rules = mod.getRegistry().getAllSpawnerRules();
        if (rules.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable("command.storynpcs.no_spawners_loaded_yaml_definitions_spawners"), false);
            return 1;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.storynpcs_spawners", rules.size()), false);
        for (var r : rules) {
            String anchor = r.isAnchored()
                    ? String.format("%s @ (%d,%d,%d)", r.getDimension(),
                            r.getAnchorX(), r.getAnchorY(), r.getAnchorZ())
                    : "unanchored";
            final var line = Component.translatableEscape("command.storynpcs.quota_every_t",
                    r.getId(), r.getTemplateId(), r.getQuota(), r.getSpawnIntervalTicks(), anchor, r.isEnabled() ? "" : " [disabled]");
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return 1;
    }

    private static int spawnerInfo(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.mod_not_initialized"));
            return 0;
        }
        var id = NamespacedId.of(
                ResourceLocationArgument.getId(ctx, "spawner_id").toString());
        var rule = mod.getRegistry().getSpawnerRule(id).orElse(null);
        if (rule == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.spawner_not_found", id));
            return 0;
        }
        String templateState = mod.getRegistry().getTemplate(rule.getTemplateId()).isPresent()
                ? "loaded" : "MISSING - spawner inert";
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.spawner_template_quota_interval_t_radius",
                    rule.getId(), rule.getTemplateId(), templateState, rule.getQuota(), rule.getSpawnIntervalTicks(), String.format("%.1f", rule.getPlacementRadiusBlocks()), rule.isCleanupOnChunkUnload(), rule.isRespawnOnDeath(), rule.isEnabled(), rule.isAnchored() ? String.format("%s @ (%d,%d,%d)", rule.getDimension(),
                        rule.getAnchorX(), rule.getAnchorY(), rule.getAnchorZ())
                        : "unanchored (inert)"), false);
        return 1;
    }

    /**
     * Convenience anchor: creates (or replaces) a spawner rule bound to the
     * executor's position/dimension through the canonical spawner.replace op —
     * the same operation a YAML file or editor save would take.
     */
    private static int placeSpawner(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        var service = mod != null ? mod.getApplicationService() : null;
        if (service == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var spawnerId = NamespacedId.of(
                ResourceLocationArgument.getId(ctx, "spawner_id").toString());
        var templateId = NamespacedId.of(
                ResourceLocationArgument.getId(ctx, "template_id").toString());
        if (!com.storynpcs.runtime.orchestration.SpawnDefinitions.isKnown(mod.getRegistry(), templateId)) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.template_not_found", templateId));
            return 0;
        }
        // Service detaches the payload internally — a fresh bean is safe here.
        var rule = new com.storynpcs.creator.template.SpawnerRule();
        rule.setId(spawnerId);
        rule.setTemplateId(templateId);
        var pos = ctx.getSource().getPosition();
        rule.setDimension(ctx.getSource().getLevel().dimension().location().toString());
        rule.setAnchorX((int) Math.floor(pos.x));
        rule.setAnchorY((int) Math.floor(pos.y));
        rule.setAnchorZ((int) Math.floor(pos.z));
        var result = service.saveSpawner(
                commandMutationRequest(ctx, service, "spawner", "replace", spawnerId), rule);
        if (!result.applied()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.spawner_save_rejected", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.placed_spawner_template_at",
                    spawnerId, templateId, rule.getDimension(), rule.getAnchorX(), rule.getAnchorY(), rule.getAnchorZ()), true);
        return 1;
    }

    private static int deleteSpawner(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        var service = mod != null ? mod.getApplicationService() : null;
        if (service == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var id = NamespacedId.of(
                ResourceLocationArgument.getId(ctx, "spawner_id").toString());
        var result = service.deleteSpawner(
                commandMutationRequest(ctx, service, "spawner", "delete", id));
        if (!result.applied()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.spawner_delete_rejected", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.deleted_spawner_owned_actors_remain_in", id), true);
        return 1;
    }

    /** {@code template delete <template_id>} — canonical template removal (P9-3). */
    private static int deleteTemplate(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        var service = mod != null ? mod.getApplicationService() : null;
        if (service == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var id = NamespacedId.of(
                ResourceLocationArgument.getId(ctx, "template_id").toString());
        var result = service.deleteTemplate(
                commandMutationRequest(ctx, service, "template", "delete", id));
        if (!result.applied()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.template_delete_rejected", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.deleted_template", id), true);
        return 1;
    }

    // ── P8-3 world tools ─────────────────────────────────────────────────────

    private static int listWorldTools(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var tools = mod.getRegistry().getAllWorldTools();
        if (tools.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable("command.storynpcs.no_world_tools_loaded_worldtools_yaml"), false);
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.world_tool_s", tools.size()), false);
        for (var tool : tools) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.family_block_budget_hooks",
                    tool.getId(), tool.getFamily(), tool.getBlockId() == null ? "none" : tool.getBlockId(), tool.getMaxBlocksPerActivation(), tool.getHooks().size()), false);
        }
        return tools.size();
    }

    /** Shows the tool's reversible/irreversible op catalog — the preview contract. */
    private static int showWorldTool(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var id = NamespacedId.of(ResourceLocationArgument.getId(ctx, "tool_id").toString());
        var tool = mod.getRegistry().getWorldTool(id).orElse(null);
        if (tool == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.world_tool_not_found", id));
            return 0;
        }
        var ops = com.storynpcs.creator.world.WorldToolOpsCatalog.opsFor(tool.getFamily());
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.family_dimension_budget",
                    tool.getId(), tool.getFamily(), tool.getDimensionId() == null ? "any" : tool.getDimensionId(), tool.getMaxBlocksPerActivation()), false);
        for (var op : ops.reversible()) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.reversible", op.opId(), op.description()), false);
        }
        for (var op : ops.irreversible()) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.logged_only", op.opId(), op.description()), false);
        }
        return ops.reversible().size() + ops.irreversible().size();
    }

    /**
     * Preview → confirm activation: the first call shows the plan and arms a
     * bounded confirmation; the matching second call executes and reports
     * each leg's exact status.
     */
    private static int activateWorldTool(CommandContext<CommandSourceStack> ctx,
                                         ResourceLocation toolLoc, net.minecraft.core.BlockPos pos) {
        var mod = modOrNull(ctx);
        var source = ctx.getSource();
        if (mod == null || !(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.translatable("command.storynpcs.only_players_can_activate_world_tools"));
            return 0;
        }
        var id = NamespacedId.of(toolLoc.toString());
        var tool = mod.getRegistry().getWorldTool(id).orElse(null);
        if (tool == null) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.world_tool_not_found", id));
            return 0;
        }
        var level = source.getLevel();
        var sessions = mod.getRuntimeSessions(source.getServer());
        long now = System.currentTimeMillis();
        String confirmTool = "worldtool:" + id;
        if (sessions.consumePosConfirmation(player.getUUID(), confirmTool,
                pos.asLong(), now) == null) {
            // Preview pass — show the plan; arm the confirm.
            var executor = mod.getWorldToolExecutor(source.getServer());
            sessions.armPosConfirmation(player.getUUID(), confirmTool, pos.asLong(), 15_000);
            source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.preview_at_would_run",
                    id, tool.getFamily(), pos.getX(), pos.getY(), pos.getZ()), false);
            for (var leg : executor.preview(tool)) {
                source.sendSuccess(() -> Component.literal(String.format(
                        "  %s%s§7", leg.reversible() ? "§a" : "§c", leg.opId())), false);
            }
            source.sendSuccess(() -> Component.translatable("command.storynpcs.run_the_same_command_within_15"), false);
            return 1;
        }
        var executor = mod.getWorldToolExecutor(source.getServer());
        var report = executor.activate(tool, level, pos, player);
        for (var leg : report.legs()) {
            source.sendSuccess(() -> Component.literal(String.format(
                    "  %s%s%s §7%s",
                    leg.status() == com.storynpcs.runtime.worldtool.WorldToolExecutor.LegStatus.APPLIED
                            || leg.status() == com.storynpcs.runtime.worldtool.WorldToolExecutor.LegStatus.LOGGED
                            ? "§a" : leg.status() == com.storynpcs.runtime.worldtool.WorldToolExecutor.LegStatus.ROLLED_BACK
                            ? "§e" : "§c",
                    leg.opId(), leg.status() == com.storynpcs.runtime.worldtool.WorldToolExecutor.LegStatus.APPLIED
                            ? "" : " [" + leg.status() + "]",
                    leg.detail() == null ? "" : "- " + leg.detail())), false);
        }
        if (!report.fullyApplied()) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.partially_failed_see_leg_report_above", id));
            return 0;
        }
        source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.activated_at", id, pos.toShortString()), true);
        return 1;
    }

    // ── P8-4 recipes ─────────────────────────────────────────────────────────

    private static int listRecipes(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var recipes = mod.getRegistry().getAllRecipes();
        if (recipes.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable("command.storynpcs.no_recipes_loaded_recipes_yaml"), false);
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.recipe_s", recipes.size()), false);
        for (var recipe : recipes) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.group_out_x",
                    recipe.getId(), recipe.getGroupId(), recipe.isShapeless() ? "shapeless" : "shaped", recipe.getOutputItemId(), recipe.getOutputCount()), false);
        }
        return recipes.size();
    }

    private static int recipeInfo(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var id = NamespacedId.of(
                ResourceLocationArgument.getId(ctx, "recipe_id").toString());
        var recipe = mod.getRegistry().getRecipe(id).orElse(null);
        if (recipe == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.recipe_not_found", id));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.group_out_x_2",
                    recipe.getId(), recipe.getGroupId(), recipe.isShapeless() ? "shapeless" : "shaped", recipe.getOutputItemId(), recipe.getOutputCount()), false);
        for (int row = 0; row < 3; row++) {
            String line = String.format("  §7| %s | %s | %s |",
                    cell(recipe.getGrid(), row * 3),
                    cell(recipe.getGrid(), row * 3 + 1),
                    cell(recipe.getGrid(), row * 3 + 2));
            ctx.getSource().sendSuccess(() -> Component.literal(line), false);
        }
        return 1;
    }

    private static String cell(java.util.List<String> grid, int i) {
        String s = i < grid.size() ? grid.get(i) : null;
        return s == null || s.isBlank() ? "·" : s;
    }

    private static int deleteRecipe(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        var service = mod != null ? mod.getApplicationService() : null;
        if (service == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var id = NamespacedId.of(
                ResourceLocationArgument.getId(ctx, "recipe_id").toString());
        var result = service.deleteRecipe(
                commandMutationRequest(ctx, service, "recipe", "delete", id));
        if (!result.applied()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.recipe_delete_rejected", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.deleted_recipe", id), true);
        return 1;
    }

    // ── P8-5 orchestration ───────────────────────────────────────────────────

    private static int listScenes(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var scenes = mod.getRegistry().getAllScenes();
        if (scenes.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable("command.storynpcs.no_scenes_loaded_scenes_yaml"), false);
            return 0;
        }
        for (var scene : scenes) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.participants_entities_duration_t_stages_recovery",
                    scene.getId(), scene.getParticipantTemplateIds().size(), scene.getMaxEntities(), scene.getMaxDurationTicks(), scene.getStages().size(), scene.getCancelRecovery(), mod.getSceneRuntime().isRunning(scene.getId()) ? " §a[RUNNING]" : ""), false);
        }
        return scenes.size();
    }

    private static int sceneInfo(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var id = NamespacedId.of(ResourceLocationArgument.getId(ctx, "scene_id").toString());
        var scene = mod.getRegistry().getScene(id).orElse(null);
        if (scene == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.scene_not_found", id));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.stage_s_recovery",
                    scene.getId(), scene.getStages().size(), scene.getCancelRecovery()), false);
        for (var stage : scene.getStages()) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.stage_t",
                    stage.name(), stage.durationTicks(), stage.cueText() == null ? "" : "- " + stage.cueText()), false);
        }
        for (var step : scene.getSteps()) {
            ctx.getSource().sendSuccess(() -> Component.literal(" " + step.atSeconds() + " s  " + step.npc() + "  "
                    + step.action() + (step.slot() == null ? "" : " " + step.slot()) + "  " + step.text()), false);
        }
        return scene.getStages().size() + scene.getSteps().size();
    }

    private static int startScene(CommandContext<CommandSourceStack> ctx) { return startScene(ctx, null); }

    /** @param watchers who sees it through its camera; null for those whom the scene itself names */
    private static int startScene(CommandContext<CommandSourceStack> ctx, java.util.Collection<ServerPlayer> watchers) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var id = NamespacedId.of(ResourceLocationArgument.getId(ctx, "scene_id").toString());
        var scene = mod.getRegistry().getScene(id).orElse(null);
        if (scene == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.scene_not_found", id));
            return 0;
        }
        var result = mod.getSceneRuntime().start(scene, ctx.getSource().getLevel(),
                net.minecraft.core.BlockPos.containing(ctx.getSource().getPosition()),
                ctx.getSource().getLevel().getGameTime(), ctx.getSource().getPlayer(), watchers);
        if (result.outcome() == com.storynpcs.runtime.orchestration.SceneRuntime.StartOutcome.NOBODY_THERE) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.scene_nobody_there", id));
            return 0;
        }
        // It plays already, and these players see the rest of it.
        if (result.outcome() == com.storynpcs.runtime.orchestration.SceneRuntime.StartOutcome.ALREADY_RUNNING
                && watchers != null && watchers.stream().anyMatch(mod.getSceneRuntime().cutscenes()::isWatching)) return 1;
        if (!result.started()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.scene_did_not_start",
                    id, result.outcome(), (result.missingTemplate() != null
                                    ? " (" + result.missingTemplate() + ")" : "")));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.started_scene", id), true);
        return 1;
    }

    private static int cancelScene(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var id = NamespacedId.of(ResourceLocationArgument.getId(ctx, "scene_id").toString());
        boolean running = mod.getSceneRuntime().cancel(id, "cancelled by " + ctx.getSource().getTextName());
        // What a finished scene left behind is undone too.
        int reset = mod.getRegistry().getScene(id)
                .map(scene -> mod.getSceneRuntime().reset(scene, ctx.getSource().getServer())).orElse(0);
        if (!running && reset == 0) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.scene_is_not_running", id));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.cancelled_scene_recovery_applied", id), true);
        return 1;
    }

    /** {@code scene cancelall} — cancel every active scene in the caller's dimension (P9-3). */
    private static int cancelAllScenes(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        int cancelled = mod.getSceneRuntime().cancelAll(ctx.getSource().getLevel());
        final int n = cancelled;
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.cancelled_active_scene_s", n), true);
        return n;
    }

    private static int deleteScene(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        var service = mod != null ? mod.getApplicationService() : null;
        if (service == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var id = NamespacedId.of(ResourceLocationArgument.getId(ctx, "scene_id").toString());
        mod.getSceneRuntime().cancel(id, "definition deleted");
        var result = service.deleteScene(
                commandMutationRequest(ctx, service, "scene", "delete", id));
        if (!result.applied()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.scene_delete_rejected", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.deleted_scene", id), true);
        return 1;
    }

    private static int listTransforms(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var rules = mod.getRegistry().getAllTransforms();
        if (rules.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable("command.storynpcs.no_transform_rules_loaded_transforms_yaml"), false);
            return 0;
        }
        for (var rule : rules) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.policy_trigger_facets",
                    rule.getId(), rule.getTargetTemplateId(), rule.getIdentityPolicy(), rule.getTrigger(), rule.getReplacedFacets()), false);
        }
        return rules.size();
    }

    /**
     * Apply a transform rule: PRESERVE merges the template's declared facets
     * into the actor's existing definition (identity + progression kept);
     * REPLACE creates a fresh canonical definition under a derived id. The
     * live entity refresh runs through the canonical mutate path.
     */
    private static int applyTransform(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        var service = mod != null ? mod.getApplicationService() : null;
        if (service == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var ruleId = NamespacedId.of(ResourceLocationArgument.getId(ctx, "rule_id").toString());
        var npcId = NamespacedId.of(ResourceLocationArgument.getId(ctx, "npc_id").toString());
        var rule = mod.getRegistry().getTransform(ruleId).orElse(null);
        if (rule == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.transform_not_found", ruleId));
            return 0;
        }
        var template = mod.getRegistry().getTemplate(rule.getTargetTemplateId()).orElse(null);
        if (template == null || template.getDefinition() == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.transform_target_template_missing", rule.getTargetTemplateId()));
            return 0;
        }
        var source = mod.getRegistry().getNpc(npcId).orElse(null);
        if (source == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.npc_not_found_2", npcId));
            return 0;
        }
        var staged = template.instantiate(npcId);
        switch (rule.getIdentityPolicy()) {
            case PRESERVE -> {
                var result = service.mutateNpc(
                        commandMutationRequest(ctx, service, "npc", "mutate", npcId),
                        npc -> applyTransformFacets(npc, staged, rule));
                if (!result.applied()) {
                    ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.transform_rejected", result.formatReport(5)));
                    return 0;
                }
            }
            case REPLACE -> {
                // Fresh logical identity at a deterministic derived id —
                // create-first ordering means a failed retire leaves a
                // duplicate actor (recoverable), never a lost one.
                var derivedId = NamespacedId.of(ruleId.getNamespace()
                        + ":transformed/" + npcId.getPath().replace('/', '_'));
                var stagedReplace = template.instantiate(derivedId);
                var created = service.createNpc(
                        commandMutationRequest(ctx, service, "npc", "create", derivedId),
                        stagedReplace);
                if (!created.applied() && !created.duplicate()) {
                    ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.transform_rejected", created.formatReport(5)));
                    return 0;
                }
                var retired = service.deleteNpc(
                        commandMutationRequest(ctx, service, "npc", "delete", npcId));
                if (!retired.applied() && !retired.duplicate()) {
                    ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.transformed_but_source_retire_was_rejected", npcId, derivedId, retired.formatReport(5)), true);
                    return 0;
                }
            }
        }
        mod.getEventPublisher().publish(
                new com.storynpcs.api.event.P85OrchestrationEvents.NpcTransformEvent(
                        null, ruleId, rule.getIdentityPolicy().name(),
                        "applied to " + npcId));
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.transformed_via", npcId, ruleId, rule.getIdentityPolicy()), true);
        return 1;
    }

    /** Facet-level merge — only declared facets are overwritten. */
    private static void applyTransformFacets(com.storynpcs.domain.npc.NpcDefinition target,
            com.storynpcs.domain.npc.NpcDefinition staged,
            com.storynpcs.creator.transform.TransformRule rule) {
        for (String facet : rule.getReplacedFacets()) {
            switch (facet) {
                case "display" -> target.setDisplay(staged.getDisplay());
                case "stats" -> target.setStats(staged.getStats());
                case "ai" -> target.setAi(staged.getAi());
                case "inventory" -> target.setInventory(staged.getInventory());
                case "rules" -> target.setRules(staged.getRules());
                case "abilities" -> target.setAbilities(staged.getAbilities());
                default -> { /* unknown facets are reported by the validator, never applied */ }
            }
        }
    }

    private static int deleteTransform(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        var service = mod != null ? mod.getApplicationService() : null;
        if (service == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var id = NamespacedId.of(ResourceLocationArgument.getId(ctx, "rule_id").toString());
        var result = service.deleteTransform(
                commandMutationRequest(ctx, service, "transform", "delete", id));
        if (!result.applied()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.transform_delete_rejected", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.deleted_transform", id), true);
        return 1;
    }

    private static int listNaturalSpawns(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var rules = mod.getRegistry().getAllNaturalSpawns();
        if (rules.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable("command.storynpcs.no_natural_spawn_rules_loaded_naturalspawns"), false);
            return 0;
        }
        for (var rule : rules) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.weight_cap_dim_mindist",
                    rule.getId(), rule.getTemplateId(), rule.getWeight(), rule.getMaxPerDimension(), String.format("%.0f", rule.getMinPlayerDistanceBlocks()), rule.getDimensionId() == null ? "" : ", dim=" + rule.getDimensionId(), rule.isEnabled() ? "" : " §c[disabled]"), false);
        }
        return rules.size();
    }

    private static int deleteNaturalSpawn(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        var service = mod != null ? mod.getApplicationService() : null;
        if (service == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var id = NamespacedId.of(ResourceLocationArgument.getId(ctx, "rule_id").toString());
        var result = service.deleteNaturalSpawn(
                commandMutationRequest(ctx, service, "naturalspawn", "delete", id));
        if (!result.applied()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.natural_spawn_delete_rejected", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.deleted_natural_spawn_rule", id), true);
        return 1;
    }

    // ── P8-6 custom-GUI / preset / overlay commands ─────────────────────────

    private static int listGuiLayouts(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var layouts = mod.getRegistry().getAllGuiLayouts();
        if (layouts.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable("command.storynpcs.no_gui_layouts_loaded_guilayouts_yaml"), false);
            return 0;
        }
        for (var layout : layouts) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.root",
                    layout.getId(), (layout.getRoot() == null ? "none" : layout.getRoot().getName())), false);
        }
        return layouts.size();
    }

    private static int showGuiLayout(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var id = NamespacedId.of(ResourceLocationArgument.getId(ctx, "layout_id").toString());
        var layout = mod.getRegistry().getGuiLayout(id).orElse(null);
        if (layout == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.layout_not_found", id));
            return 0;
        }
        printGuiElement(ctx, layout.getRoot(), "root", 0);
        return 1;
    }

    private static void printGuiElement(CommandContext<CommandSourceStack> ctx,
            com.storynpcs.creator.gui.CustomGuiLayout.GuiElement el, String path, int depth) {
        if (el == null || depth > com.storynpcs.creator.gui.CustomGuiLayout.MAX_DEPTH) {
            return;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(
                "  §7" + "  ".repeat(depth) + path + " [" + el.getType() + "] "
                        + el.getWidth() + "x" + el.getHeight()
                        + (el.getTextureRef() != null ? " tex=" + el.getTextureRef() : "")), false);
        for (var child : el.getChildren()) {
            printGuiElement(ctx, child, child.getName(), depth + 1);
        }
    }

    /**
     * Preview ≠ commit — validates the layout and reports a bounded structural
     * projection without any registry write or file mutation.
     */
    private static int previewGuiLayout(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var id = NamespacedId.of(ResourceLocationArgument.getId(ctx, "layout_id").toString());
        var layout = mod.getRegistry().getGuiLayout(id).orElse(null);
        if (layout == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.layout_not_found", id));
            return 0;
        }
        var diagnostics = layout.validate();
        int[] stats = {0, 0}; // count, maxDepth
        measureGuiElement(layout.getRoot(), 1, stats);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.preview_element_s_depth_diagnostics_error",
                    id, stats[0], stats[1], diagnostics.getErrors().size()), false);
        if (diagnostics.hasErrors()) {
            ctx.getSource().sendFailure(Component.literal(
                    diagnostics.formatReport(5)));
        }
        return 1;
    }

    /** {@code layout open <id>} — push the authored layout to the calling player. */
    private static int openGuiLayout(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        if (!(source.getEntity() instanceof net.minecraft.server.level.ServerPlayer player)) {
            source.sendFailure(Component.translatable("command.storynpcs.custom_guis_open_for_players_only"));
            return 0;
        }
        return openGuiLayoutFor(ctx, player);
    }

    /** {@code layout open <id> <player>} — op pushes the layout to a target. */
    private static int openGuiLayoutFor(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        net.minecraft.server.level.ServerPlayer target;
        try {
            target = net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            return 0;
        }
        return openGuiLayoutFor(ctx, target);
    }

    private static int openGuiLayoutFor(CommandContext<CommandSourceStack> ctx,
                                        net.minecraft.server.level.ServerPlayer target) {
        var mod = modOrNull(ctx);
        if (mod == null || mod.getRegistry() == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var id = NamespacedId.of(ResourceLocationArgument.getId(ctx, "layout_id").toString());
        var layout = mod.getRegistry().getGuiLayout(id).orElse(null);
        if (layout == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.layout_not_found", id));
            return 0;
        }
        var diagnostics = layout.validate();
        if (diagnostics.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.layout_fails_validation_refusing_to_open", diagnostics.formatReport(5)));
            return 0;
        }
        com.storynpcs.network.StoryNpcsNetwork.sendCustomGuiOpen(target, layout);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.opened_gui_for", id, target.getGameProfile().getName()), false);
        return 1;
    }

    private static void measureGuiElement(
            com.storynpcs.creator.gui.CustomGuiLayout.GuiElement el, int depth, int[] stats) {
        if (el == null) {
            return;
        }
        stats[0]++;
        stats[1] = Math.max(stats[1], depth);
        for (var child : el.getChildren()) {
            measureGuiElement(child, depth + 1, stats);
        }
    }

    private static int deleteGuiLayout(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        var service = mod != null ? mod.getApplicationService() : null;
        if (service == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var id = NamespacedId.of(ResourceLocationArgument.getId(ctx, "layout_id").toString());
        var result = service.deleteGuiLayout(
                commandMutationRequest(ctx, service, "guilayout", "delete", id));
        if (!result.applied()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.layout_delete_rejected", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.deleted_gui_layout", id), true);
        return 1;
    }

    private static int listModelPresets(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var presets = mod.getRegistry().getAllModelPresets();
        if (presets.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable("command.storynpcs.no_model_presets_loaded_presets_yaml"), false);
            return 0;
        }
        for (var preset : presets) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.layer_s_texture_s",
                    preset.getId(), preset.getModelRef(), preset.getLayers().size(), preset.getTextureRefs().size(), preset.getDisplayName().isBlank() ? "" : " \"" + preset.getDisplayName() + "\""),
                    false);
        }
        return presets.size();
    }

    private static int showModelPreset(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var id = NamespacedId.of(ResourceLocationArgument.getId(ctx, "preset_id").toString());
        var preset = mod.getRegistry().getModelPreset(id).orElse(null);
        if (preset == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.preset_not_found", id));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.preset", preset.getId(), preset.getModelRef()), false);
        for (var layer : preset.getLayers()) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.layer",
                    layer.getName(), String.format("%06x", layer.getRgb())), false);
        }
        for (var tex : preset.getTextureRefs()) {
            ctx.getSource().sendSuccess(() -> Component.literal("  §7texture " + tex), false);
        }
        return 1;
    }

    private static int deleteModelPreset(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        var service = mod != null ? mod.getApplicationService() : null;
        if (service == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var id = NamespacedId.of(ResourceLocationArgument.getId(ctx, "preset_id").toString());
        var result = service.deleteModelPreset(
                commandMutationRequest(ctx, service, "modelpreset", "delete", id));
        if (!result.applied()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.preset_delete_rejected", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.deleted_model_preset", id), true);
        return 1;
    }

    private static int listOverlays(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        var source = ctx.getSource();
        if (mod == null || !(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.translatable("command.storynpcs.player_context_required"));
            return 0;
        }
        int nowTick = (int) (source.getLevel().getGameTime() & 0x7FFFFFFF);
        var active = mod.getOverlaySessions(source.getServer()).active(player.getUUID(), nowTick);
        if (active.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("command.storynpcs.no_active_overlays"), false);
            return 0;
        }
        for (var overlay : active) {
            source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.expires",
                    overlay.overlayId(), overlay.elementId(), overlay.expiryTick()), false);
        }
        return active.size();
    }

    private static int showOverlay(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        var source = ctx.getSource();
        if (mod == null || !(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.translatable("command.storynpcs.player_context_required"));
            return 0;
        }
        var layoutId = NamespacedId.of(ResourceLocationArgument.getId(ctx, "layout_id").toString());
        var elementName = StringArgumentType.getString(ctx, "element_name");
        int duration = IntegerArgumentType.getInteger(ctx, "duration_ticks");
        if (mod.getRegistry().getGuiLayout(layoutId).isEmpty()) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.layout_not_found", layoutId));
            return 0;
        }
        int nowTick = (int) (source.getLevel().getGameTime() & 0x7FFFFFFF);
        var session = mod.getOverlaySessions(source.getServer());
        // Ensure the player session exists — login opens it, but the overlay
        // command must not silently no-op on an edge-case join.
        if (session.playerOf(player.getUUID()).isEmpty()) {
            session.openSession(player.getUUID(), player.getUUID());
        }
        var overlay = session.show(player.getUUID(), elementName, duration, nowTick);
        if (overlay == null) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.overlay_rejected_session_full_max_or",
                    com.storynpcs.creator.gui.OverlaySession.MAX_OVERLAYS_PER_SESSION));
            return 0;
        }
        mod.getEventPublisher().publish(
                new com.storynpcs.api.event.P86GuiEvents.OverlayShownEvent(
                        layoutId, elementName, player.getUUID(), overlay.overlayId(),
                        overlay.expiryTick()));
        source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.overlay_shown_t", overlay.overlayId(), elementName, duration), true);
        return 1;
    }

    private static int linkNpc(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        UUID actor = parseUuid(ctx, "actor_uuid");
        UUID target = parseUuid(ctx, "target_uuid");
        if (actor == null || target == null) {
            return 0;
        }
        // Membership check for the two endpoints only — direct UUID resolution,
        // never a level-wide entity scan.
        var level = ctx.getSource().getLevel();
        var known = new java.util.HashSet<UUID>();
        for (UUID u : java.util.List.of(actor, target)) {
            if (level.getEntity(u) instanceof com.storynpcs.entity.StoryNpcEntity) {
                known.add(u);
            }
        }
        var reject = mod.getLinkedNpcRuntime().link(actor, target, known);
        if (reject != null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.link_rejected", reject));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.linked", actor, target), true);
        return 1;
    }

    private static int unlinkNpc(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        UUID actor = parseUuid(ctx, "actor_uuid");
        if (actor == null) {
            return 0;
        }
        if (!mod.getLinkedNpcRuntime().unlink(actor)) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.no_link_on", actor));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.unlinked", actor), true);
        return 1;
    }

    private static int listTimers(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var timers = mod.getTimerRuntime().timers();
        if (timers.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable("command.storynpcs.no_scheduled_timers"), false);
            return 0;
        }
        for (var t : timers.values()) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.actor_event_next_period_t",
                    t.timerId(), t.actorId(), t.eventId(), t.nextFireTick(), t.periodTicks()), false);
        }
        return timers.size();
    }

    private static int scheduleTimer(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        UUID actor = parseUuid(ctx, "actor_uuid");
        if (actor == null) {
            return 0;
        }
        long first = ctx.getSource().getLevel().getGameTime()
                + IntegerArgumentType.getInteger(ctx, "delay_ticks");
        try {
            var entry = mod.getTimerRuntime().schedule(actor, first,
                    IntegerArgumentType.getInteger(ctx, "period_ticks"),
                    StringArgumentType.getString(ctx, "event_id"));
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.scheduled_timer", entry.timerId(), entry.eventId()), true);
            return 1;
        } catch (java.io.IOException e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.timer_persist_failed", e.getMessage()));
            return 0;
        }
    }

    private static int cancelTimer(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        UUID timer = parseUuid(ctx, "timer_id");
        if (timer == null) {
            return 0;
        }
        if (!mod.getTimerRuntime().cancel(timer)) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.no_such_timer", timer));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.cancelled_timer", timer), true);
        return 1;
    }

    private static UUID parseUuid(CommandContext<CommandSourceStack> ctx, String arg) {
        try {
            return UUID.fromString(StringArgumentType.getString(ctx, arg));
        } catch (IllegalArgumentException e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.is_not_a_valid_uuid", StringArgumentType.getString(ctx, arg)));
            return null;
        }
    }

    // ── P11-1 definition import ──────────────────────────────────────────────

    private static final java.util.Set<String> IMPORT_FAMILY_DIRS =
            java.util.Set.of("npcs", "dialogues", "quests", "factions", "templates");

    private static int runImport(CommandContext<CommandSourceStack> ctx,
                                 String policyName, boolean dryRun) {
        var mod = modOrNull(ctx);
        var service = mod != null ? mod.getApplicationService() : null;
        if (service == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.service_unavailable"));
            return 0;
        }
        var policy = switch (policyName.toLowerCase(java.util.Locale.ROOT)) {
            case "skip" -> com.storynpcs.migration.ConflictPolicy.SKIP;
            case "fail" -> com.storynpcs.migration.ConflictPolicy.FAIL;
            case "replace" -> com.storynpcs.migration.ConflictPolicy.REPLACE;
            case "rename" -> com.storynpcs.migration.ConflictPolicy.RENAME;
            default -> null;
        };
        if (policy == null) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.unknown_policy_skip_fail_replace_rename", policyName));
            return 0;
        }
        String packageName = StringArgumentType.getString(ctx, "package");
        if (!packageName.matches("[a-zA-Z0-9_.-]+") || packageName.contains("..")) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.invalid_package_name_a_single_safe"));
            return 0;
        }
        var server = ctx.getSource().getServer();
        var worldDir = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT);
        var importDir = worldDir.resolve("storynpcs").resolve("import").resolve(packageName);
        if (CUSTOMNPCS_FOLDER.equals(packageName) && !java.nio.file.Files.isDirectory(importDir)) {
            importDir = worldDir.resolve(CUSTOMNPCS_FOLDER); // the mod's own folder of this world, only read
        }
        if (!java.nio.file.Files.isDirectory(importDir)) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.import_package_not_found", importDir.toString()));
            return 0;
        }
        java.util.Map<String, java.util.Map<String, String>> documents = new java.util.TreeMap<>();
        try (var stream = java.nio.file.Files.walk(importDir)) {
            for (var file : stream.filter(java.nio.file.Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".yaml") || p.toString().endsWith(".yml"))
                    .sorted().toList()) {
                var parent = file.getParent().getFileName().toString().toLowerCase(java.util.Locale.ROOT);
                String family = switch (parent) {
                    case "npcs", "npc" -> "npc";
                    case "dialogues", "dialogue" -> "dialogue";
                    case "quests", "quest" -> "quest";
                    case "factions", "faction" -> "faction";
                    case "templates", "template" -> "template";
                    case "transports", "transport" -> "transport";
                    case "recipes", "recipe" -> "recipe";
                    case "regions", "region" -> "region";
                    case "titles", "title" -> "title";
                    case "checks", "check" -> "check";
                    case "boards", "board" -> "board";
                    case "dungeons", "dungeon" -> "dungeon";
                    case "sites", "site" -> "site";
                    case "scenes", "scene" -> "scene";
                    case "scripts", "script" -> "script";
                    default -> parent; // forwarded so the importer can quarantine it
                };
                documents.computeIfAbsent(family, k -> new java.util.TreeMap<>())
                        .put(file.getFileName().toString(), java.nio.file.Files.readString(file));
            }
        } catch (java.io.IOException e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.could_not_read_import_package", e.getMessage()));
            return 0;
        }
        if (documents.isEmpty()) {
            return importCustomNpcs(ctx, mod, packageName, importDir, policy, dryRun);
        }
        var definitionsRoot = mod.getLoader().getLastLoadedRootPath();
        if (definitionsRoot == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.definitions_root_unknown_world_not_fully"));
            return 0;
        }
        var sink = new com.storynpcs.migration.RegistryImportSink(
                service, mod.getRegistry());
        var importer = new com.storynpcs.migration.DefinitionImporter();
        var source = new com.storynpcs.migration.ImportSource(
                com.storynpcs.migration.ImportSource.Kind.STORYNPCS_YAML_PACKAGE,
                packageName, com.storynpcs.migration.ImportSource.CURRENT_FORMAT_VERSION,
                importDir.toString());
        var plan = importer.plan(source, policy, documents, sink);
        var report = dryRun ? importer.dryRun(plan) : importer.apply(plan, sink);
        if (!dryRun) {
            // Import applies/rollbacks go through non-canonical sink ops — re-evaluate
            // live dialogue sessions against the post-apply registry (P5-1 reload
            // invalidation parity with canonical mutations).
            service.notifyDialogueDefinitionsReloaded();
            service.notifyRecipesLoaded("import");
        }
        final boolean wasDryRun = report.dryRun();
        long applied = report.count(com.storynpcs.migration.ImportReport.StepResult.Outcome.APPLIED);
        long wouldApply = report.count(com.storynpcs.migration.ImportReport.StepResult.Outcome.WOULD_APPLY);
        long quarantined = report.count(com.storynpcs.migration.ImportReport.StepResult.Outcome.QUARANTINED);
        long failed = report.count(com.storynpcs.migration.ImportReport.StepResult.Outcome.FAILED);
        long skipped = report.count(com.storynpcs.migration.ImportReport.StepResult.Outcome.SKIPPED);
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.import_policy_apply_skip_quarantine_failed",
                    wasDryRun ? "dry-run" : "apply", packageName, policyName, wasDryRun ? wouldApply : applied, skipped, quarantined, failed, report.rollbackOutcome()), true);
        for (var r : report.steps()) {
            String resSuffix = r.referencedResources().isEmpty() ? ""
                    : " §8res[" + String.join(", ", r.referencedResources()) + "]";
            final var line = Component.literal(String.format("  §7[%s] %s/%s%s - %s%s",
                    r.outcome(), r.family(), r.sourceName(),
                    r.resolvedId() != null && !r.resolvedId().equals(r.definitionId())
                            ? "→" + r.resolvedId() : "",
                    r.detail(), resSuffix));
            ctx.getSource().sendSuccess(() -> line, false);
        }
        if (!report.failureReason().isBlank()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.text", report.failureReason()));
        }
        return report.steps().isEmpty() ? 0 : 1;
    }

    /** The folder CustomNPCs keeps in a world, and the import name that means it. */
    private static final String CUSTOMNPCS_FOLDER = com.storynpcs.migration.cnpc.CnpcImport.FOLDER;
    private static final int IMPORT_LOSSES_IN_CHAT = 12;
    /** More definitions than this take the server about ten seconds or longer. */
    private static final int LARGE_IMPORT = 1000;

    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestImports(
            CommandContext<CommandSourceStack> ctx, com.mojang.brigadier.suggestion.SuggestionsBuilder builder) {
        var worldDir = ctx.getSource().getServer()
                .getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT);
        var names = new java.util.TreeSet<String>();
        if (java.nio.file.Files.isDirectory(worldDir.resolve(CUSTOMNPCS_FOLDER))) names.add(CUSTOMNPCS_FOLDER);
        try (var folders = java.nio.file.Files.list(worldDir.resolve("storynpcs").resolve("import"))) {
            folders.filter(java.nio.file.Files::isDirectory).forEach(folder -> names.add(folder.getFileName().toString()));
        } catch (java.io.IOException nothingToImport) {
            // no import folder yet
        }
        return net.minecraft.commands.SharedSuggestionProvider.suggest(names, builder);
    }

    /** Files of CustomNPCs: tells in plain words what comes over and what does not. */
    private static int importCustomNpcs(CommandContext<CommandSourceStack> ctx, StoryNpcs mod, String packageName,
                                        java.nio.file.Path folder, com.storynpcs.migration.ConflictPolicy policy,
                                        boolean dryRun) {
        var source = ctx.getSource();
        if (policy == com.storynpcs.migration.ConflictPolicy.RENAME) {
            // Renamed NPCs would still open the conversations of the first import.
            source.sendFailure(Component.translatable("command.storynpcs.import.no_rename"));
            return 0;
        }
        if (mod.getLoader().getLastLoadedRootPath() == null) {
            source.sendFailure(Component.translatable("command.storynpcs.definitions_root_unknown_world_not_fully"));
            return 0;
        }
        com.storynpcs.migration.cnpc.CnpcImport.Result result;
        try {
            result = new com.storynpcs.migration.cnpc.CnpcImport(source.getServer(), mod, folder)
                    .run(packageName, policy, dryRun);
        } catch (java.io.IOException | java.io.UncheckedIOException e) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.could_not_read_import_package", e.getMessage()));
            return 0;
        }
        if (result == null) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.import.nothing", folder.toString()));
            return 0;
        }
        var summary = result.summary();
        var report = summary.report();
        boolean worked = report.failureReason().isBlank();
        if (!worked) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.import.failed", report.failureReason()));
        } else if (dryRun) {
            source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.import.preview",
                    summary.count(com.storynpcs.migration.ImportReport.StepResult.Outcome.WOULD_APPLY)), false);
        } else {
            source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.import.done",
                    summary.count(com.storynpcs.migration.ImportReport.StepResult.Outcome.APPLIED)), true);
        }
        if (summary.any(com.storynpcs.migration.ImportReport.StepResult.Outcome.SKIPPED) && worked) {
            source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.import.already_here",
                    summary.count(com.storynpcs.migration.ImportReport.StepResult.Outcome.SKIPPED))
                    .withStyle(net.minecraft.ChatFormatting.GRAY), false);
        }
        if (worked) {
            tellWorldImport(source, result, dryRun);
            var losses = summary.losses();
            if (!losses.isEmpty()) {
                source.sendSuccess(() -> Component.translatable("command.storynpcs.import.lost")
                        .withStyle(net.minecraft.ChatFormatting.YELLOW), false);
            }
            for (var loss : losses.subList(0, Math.min(losses.size(), IMPORT_LOSSES_IN_CHAT))) {
                source.sendSuccess(() -> Component.literal(" - ")
                        .append(Component.literal(loss.name()).withStyle(net.minecraft.ChatFormatting.WHITE))
                        .append(": " + String.join("; ", loss.what()))
                        .withStyle(net.minecraft.ChatFormatting.GRAY), false);
            }
            if (losses.size() > IMPORT_LOSSES_IN_CHAT) {
                int more = losses.size() - IMPORT_LOSSES_IN_CHAT;
                source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.import.lost_more", more)
                        .withStyle(net.minecraft.ChatFormatting.GRAY), false);
            }
        }
        var reportFile = source.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .resolve("storynpcs").resolve("import-reports").resolve(packageName + ".txt").normalize();
        try {
            java.nio.file.Files.createDirectories(reportFile.getParent());
            java.nio.file.Files.writeString(reportFile, summary.fullText());
            source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.import.report", reportFile.toString())
                    .withStyle(net.minecraft.ChatFormatting.GRAY), false);
        } catch (java.io.IOException e) {
            source.sendFailure(Component.translatableEscape("command.storynpcs.import.report_failed", e.getMessage()));
        }
        if (dryRun && worked) {
            if (report.count(com.storynpcs.migration.ImportReport.StepResult.Outcome.WOULD_APPLY) > LARGE_IMPORT) {
                source.sendSuccess(() -> Component.translatable("command.storynpcs.import.large")
                        .withStyle(net.minecraft.ChatFormatting.YELLOW), false);
            }
            String command = "/storynpcs import " + packageName + (policy
                    == com.storynpcs.migration.ConflictPolicy.SKIP ? "" : " " + policy.name().toLowerCase(java.util.Locale.ROOT)) + " apply";
            source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.import.how_to_apply",
                    Component.literal(command).withStyle(style -> style.withColor(net.minecraft.ChatFormatting.GREEN)
                            .withClickEvent(new net.minecraft.network.chat.ClickEvent(
                                    net.minecraft.network.chat.ClickEvent.Action.SUGGEST_COMMAND, command)))), false);
        }
        return worked ? 1 : 0;
    }

    /** The NPCs in the world and the players, which are no definitions. */
    private static void tellWorldImport(CommandSourceStack source, com.storynpcs.migration.cnpc.CnpcImport.Result result,
                                        boolean dryRun) {
        String when = dryRun ? "command.storynpcs.import.preview." : "command.storynpcs.import.done.";
        if (result.standing() > 0) {
            source.sendSuccess(() -> Component.translatableEscape(when + "standing", result.standing()), !dryRun);
        }
        if (result.blocks() > 0) {
            source.sendSuccess(() -> Component.translatableEscape(when + "blocks", result.blocks()), !dryRun);
        }
        if (result.buildings() > 0) {
            source.sendSuccess(() -> Component.translatableEscape(when + "buildings", result.buildings()), !dryRun);
        }
        if (result.players() > 0) {
            source.sendSuccess(() -> Component.translatableEscape(when + "players", result.players(), result.stacks()),
                    !dryRun);
        }
        if (result.standingOld() + result.banksOld() > 0) {
            source.sendSuccess(() -> Component.translatableEscape("command.storynpcs.import.world_already_here",
                    result.standingOld(), result.banksOld()).withStyle(net.minecraft.ChatFormatting.GRAY), false);
        }
        if (!dryRun && com.storynpcs.migration.cnpc.CnpcImport.modInstalled()) {
            source.sendSuccess(() -> Component.translatable("command.storynpcs.import.still_installed")
                    .withStyle(net.minecraft.ChatFormatting.YELLOW), false);
        }
    }

    // ── P2-2 persistence store manifest ─────────────────────────────────────

    private static int listStores(CommandContext<CommandSourceStack> ctx) {
        ctx.getSource().sendSuccess(() -> Component.translatable("command.storynpcs.storynpcs_persistence_stores_18_store_manifest"), false);
        for (var entry : com.storynpcs.persistence.PersistenceStoreMap.all()) {
            final var line = Component.translatableEscape("command.storynpcs.issue",
                    entry.targetSymbol(), entry.ownership(), entry.status(), entry.store(), entry.ownerIssue());
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return 1;
    }

    // ── P10-2 patch-plan validation ──────────────────────────────────────────

    private static int validatePatchPlan(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.mod_not_initialized"));
            return 0;
        }
        String planName = StringArgumentType.getString(ctx, "plan");
        if (!planName.matches("[a-zA-Z0-9_.-]+") || planName.contains("..")) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.invalid_plan_name_a_single_safe"));
            return 0;
        }
        var server = ctx.getSource().getServer();
        var planFile = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .resolve("storynpcs").resolve("patches").resolve(planName + ".yaml");
        if (!java.nio.file.Files.isRegularFile(planFile)) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.patch_plan_not_found", planFile));
            return 0;
        }
        com.storynpcs.authoring.ai.PatchPlan plan;
        try {
            var mapper = new com.fasterxml.jackson.databind.ObjectMapper(
                    new com.fasterxml.jackson.dataformat.yaml.YAMLFactory());
            plan = mapper.readValue(planFile.toFile(), com.storynpcs.authoring.ai.PatchPlan.class);
        } catch (java.io.IOException e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.patch_plan_could_not_be_parsed", e.getMessage()));
            return 0;
        }
        var existingIds = new java.util.HashSet<String>();
        mod.getRegistry().getAllNpcs().forEach(n -> existingIds.add(n.getId().toString()));
        mod.getRegistry().getAllDialogues().forEach(d -> existingIds.add(d.getId().toString()));
        mod.getRegistry().getAllQuests().forEach(q -> existingIds.add(q.getId().toString()));
        mod.getRegistry().getAllFactions().forEach(f -> existingIds.add(f.getId().toString()));
        var report = new com.storynpcs.authoring.ai.PatchPlanValidator().dryRun(
                plan, com.storynpcs.authoring.ai.SchemaBundle.current(),
                existingIds, mod.getRegistry().revision());
        var diagnostics = report.diagnostics();
        ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.patch_plan_ops_dependencies",
                    planName, plan.deduplicated().ops().size(), report.dependencies().size(), diagnostics.hasErrors() ? "REJECTED" : "valid"), true);
        if (!diagnostics.getDiagnostics().isEmpty()) {
            final var issues = Component.literal(diagnostics.formatReport(10));
            ctx.getSource().sendSuccess(() -> issues, false);
        }
        for (var summary : report.operationSummary()) {
            final var line = Component.literal("  §7" + summary);
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return diagnostics.hasErrors() ? 0 : 1;
    }

    /**
     * P10-2: applies a patch plan through the canonical mutation boundary.
     * Dry-run runs first; a failing op rolls back everything the plan applied,
     * so a rejected plan never leaves a partial write. Apply scope is the
     * definition spine (npc/dialogue/quest/faction) — other families reject
     * explicitly rather than guessing.
     */
    private static int applyPatchPlan(CommandContext<CommandSourceStack> ctx) {
        var mod = modOrNull(ctx);
        if (mod == null) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.mod_not_initialized"));
            return 0;
        }
        String planName = StringArgumentType.getString(ctx, "plan");
        if (!planName.matches("[a-zA-Z0-9_.-]+") || planName.contains("..")) {
            ctx.getSource().sendFailure(Component.translatable("command.storynpcs.invalid_plan_name_a_single_safe"));
            return 0;
        }
        var server = ctx.getSource().getServer();
        var planFile = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .resolve("storynpcs").resolve("patches").resolve(planName + ".yaml");
        if (!java.nio.file.Files.isRegularFile(planFile)) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.patch_plan_not_found", planFile));
            return 0;
        }
        com.storynpcs.authoring.ai.PatchPlan plan;
        try {
            var mapper = new com.fasterxml.jackson.databind.ObjectMapper(
                    new com.fasterxml.jackson.dataformat.yaml.YAMLFactory());
            plan = mapper.readValue(planFile.toFile(), com.storynpcs.authoring.ai.PatchPlan.class);
        } catch (java.io.IOException e) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.patch_plan_could_not_be_parsed", e.getMessage()));
            return 0;
        }
        var existingIds = new java.util.HashSet<String>();
        mod.getRegistry().getAllNpcs().forEach(n -> existingIds.add(n.getId().toString()));
        mod.getRegistry().getAllDialogues().forEach(d -> existingIds.add(d.getId().toString()));
        mod.getRegistry().getAllQuests().forEach(q -> existingIds.add(q.getId().toString()));
        mod.getRegistry().getAllFactions().forEach(f -> existingIds.add(f.getId().toString()));
        int permission = Right.ADMIN.has(ctx.getSource()) ? 2 : 0;
        var report = new com.storynpcs.authoring.ai.PatchPlanApplier(
                mod.getApplicationService(), mod.getRegistry())
                .apply(plan, com.storynpcs.authoring.ai.SchemaBundle.current(),
                        existingIds, mod.getRegistry().revision(), permission);
        if (report.committed()) {
            ctx.getSource().sendSuccess(() -> Component.translatableEscape("command.storynpcs.patch_plan_applied_ops_committed", planName, report.appliedOps().size()), true);
            return 1;
        }
        ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.patch_plan_rejected_ops_applied_then", planName, report.rolledBackOps().size()));
        if (!report.diagnostics().getDiagnostics().isEmpty()) {
            final var issues = Component.literal(report.diagnostics().formatReport(10));
            ctx.getSource().sendSuccess(() -> issues, false);
        }
        return 0;
    }
}
