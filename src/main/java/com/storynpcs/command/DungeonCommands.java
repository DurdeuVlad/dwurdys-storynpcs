package com.storynpcs.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dungeon.Dungeon;
import com.storynpcs.domain.dungeon.DungeonDifficulty;
import com.storynpcs.domain.dungeon.DungeonRoom;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.worldevent.EventState;
import com.storynpcs.dungeon.Building;
import com.storynpcs.dungeon.DungeonLand;
import com.storynpcs.dungeon.Dungeons;
import com.storynpcs.dungeon.Workshop;
import com.storynpcs.editor.world.EntryIds;
import com.storynpcs.item.RegionWandItem;
import com.storynpcs.network.WorldEditor;
import com.storynpcs.permission.ContentCommands;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * {@code /storynpcs dungeon}: everybody can come along, stay, leave and return; the rest builds and runs
 * dungeons without the editor.
 */
final class DungeonCommands {

    private static final String KEY = "command.storynpcs.dungeon.";
    /** As far as {@code looking} sees. */
    private static final double SIGHT = 24;

    private DungeonCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> create() {
        return Commands.literal("dungeon")
                .then(Commands.literal("come").executes(ctx -> answer(ctx, true)))
                .then(Commands.literal("stay").executes(ctx -> answer(ctx, false)))
                .then(Commands.literal("leave").executes(DungeonCommands::leave))
                .then(Commands.literal("return").executes(DungeonCommands::goBackIn))
                .then(literal("list").executes(DungeonCommands::list))
                .then(literal("info").then(dungeon().executes(DungeonCommands::info)))
                .then(literal("status").executes(DungeonCommands::status))
                .then(literal("open")
                        .then(Commands.literal("random").executes(ctx -> open(ctx, "random", self(ctx)))
                                .then(players().executes(ctx -> open(ctx, "random", EntityArgument.getPlayers(ctx, "players")))))
                        .then(dungeon().executes(ctx -> open(ctx, id(ctx).toString(), self(ctx)))
                                .then(players().executes(ctx -> open(ctx, id(ctx).toString(), EntityArgument.getPlayers(ctx, "players"))))))
                .then(literal("try").then(dungeon().executes(ctx -> tryOut(ctx, null))
                        .then(difficulty().executes(ctx -> tryOut(ctx, StringArgumentType.getString(ctx, "difficulty"))))))
                .then(literal("end").then(player()
                        .then(Commands.literal("won").executes(ctx -> end(ctx, EventState.Result.WON)))
                        .then(Commands.literal("lost").executes(ctx -> end(ctx, EventState.Result.LOST)))
                        .then(Commands.literal("cancel").executes(ctx -> end(ctx, EventState.Result.NONE)))))
                .then(literal("skip").executes(ctx -> skip(ctx, ctx.getSource().getPlayerOrException()))
                        .then(player().executes(ctx -> skip(ctx, EntityArgument.getPlayer(ctx, "player")))))
                .then(literal("goto").then(player().executes(DungeonCommands::goTo)))
                .then(literal("reset").then(players().then(dungeon().executes(DungeonCommands::reset))))
                .then(literal("create").then(name().executes(DungeonCommands::createDungeon)))
                .then(literal("capture")
                        .then(Commands.literal("marked").then(name().executes(DungeonCommands::captureMarked)))
                        .then(Commands.literal("from").then(Commands.argument("corner", BlockPosArgument.blockPos())
                                .then(Commands.argument("other_corner", BlockPosArgument.blockPos()).then(name()
                                        .executes(ctx -> capture(ctx, box(BlockPosArgument.getBlockPos(ctx, "corner"),
                                                BlockPosArgument.getBlockPos(ctx, "other_corner")))))))))
                .then(literal("new").executes(DungeonCommands::openNew))
                .then(literal("edit").then(dungeon().executes(DungeonCommands::openEditor)))
                .then(literal("build").then(dungeon().executes(DungeonCommands::build)))
                .then(literal("save").executes(ctx -> saveBuilding(ctx, siteHere(ctx), false))
                        .then(dungeon().executes(ctx -> saveBuilding(ctx, id(ctx), false))))
                .then(literal("close").then(dungeon().executes(DungeonCommands::askClose)
                        .then(Commands.literal("save").executes(ctx -> saveBuilding(ctx, id(ctx), true)))
                        .then(Commands.literal("discard").executes(DungeonCommands::discard))))
                .then(literal("where").executes(DungeonCommands::where))
                .then(literal("enable").then(dungeon().executes(ctx -> enable(ctx, true))))
                .then(literal("disable").then(dungeon().executes(ctx -> enable(ctx, false))))
                .then(literal("delete").then(dungeon().executes(DungeonCommands::delete)))
                .then(literal("set").then(dungeon().then(path().then(value(false)
                        .executes(ctx -> edit(ctx, dungeon -> DungeonPath.set(dungeon, path(ctx), value(ctx), places(ctx))))))))
                .then(literal("add").then(dungeon().then(path().then(value(true)
                        .executes(ctx -> edit(ctx, dungeon -> DungeonPath.add(dungeon, path(ctx), value(ctx), places(ctx))))))))
                .then(literal("remove").then(dungeon().then(path()
                        .executes(ctx -> edit(ctx, dungeon -> DungeonPath.remove(dungeon, path(ctx)))))));
    }

    // ---- arguments ----

    private static LiteralArgumentBuilder<CommandSourceStack> literal(String word) {
        return Commands.literal(word).requires(Right.DUNGEONS::has);
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> dungeon() {
        return Commands.argument("dungeon_id", ResourceLocationArgument.id()).suggests((ctx, builder) ->
                SharedSuggestionProvider.suggest(mod(ctx).getRegistry().getAllDungeons().stream()
                        .map(dungeon -> dungeon.getId().toString()), builder));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> difficulty() {
        return Commands.argument("difficulty", StringArgumentType.word()).suggests((ctx, builder) ->
                SharedSuggestionProvider.suggest(mod(ctx).getRegistry().getDungeon(id(ctx)).stream()
                        .flatMap(dungeon -> dungeon.getDifficulties().stream()).map(DungeonDifficulty::getKey), builder));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> name() {
        return Commands.argument("name", StringArgumentType.greedyString());
    }

    private static RequiredArgumentBuilder<CommandSourceStack, net.minecraft.commands.arguments.selector.EntitySelector> players() {
        return Commands.argument("players", EntityArgument.players());
    }

    private static RequiredArgumentBuilder<CommandSourceStack, net.minecraft.commands.arguments.selector.EntitySelector> player() {
        return Commands.argument("player", EntityArgument.player());
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> path() {
        return Commands.argument("path", StringArgumentType.word()).suggests((ctx, builder) ->
                SharedSuggestionProvider.suggest(DungeonPath.suggest(mod(ctx).getRegistry().getDungeon(id(ctx)).orElse(null),
                        builder.getRemaining()), builder));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> value(boolean adding) {
        return Commands.argument("value", StringArgumentType.greedyString()).suggests((ctx, builder) ->
                SharedSuggestionProvider.suggest(DungeonPath.suggestValues(path(ctx), adding), builder));
    }

    // ---- helpers ----

    private static StoryNpcs mod(CommandContext<CommandSourceStack> ctx) {
        return StoryNpcsAccess.require(ctx.getSource().getLevel());
    }

    private static Dungeons dungeons(CommandContext<CommandSourceStack> ctx) { return mod(ctx).getDungeons(); }

    private static NamespacedId id(CommandContext<CommandSourceStack> ctx) {
        return NamespacedId.of(ResourceLocationArgument.getId(ctx, "dungeon_id").toString());
    }

    private static String path(CommandContext<CommandSourceStack> ctx) { return StringArgumentType.getString(ctx, "path"); }

    private static String value(CommandContext<CommandSourceStack> ctx) { return StringArgumentType.getString(ctx, "value"); }

    private static List<ServerPlayer> self(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return List.of(ctx.getSource().getPlayerOrException());
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        return fail(ctx, PlayerText.of(KEY + key, args));
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, Component why) {
        ctx.getSource().sendFailure(why);
        return 0;
    }

    private static int done(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + key, args), true);
        return 1;
    }

    private static void say(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + key, args), false);
    }

    private static Dungeon find(CommandContext<CommandSourceStack> ctx) {
        Dungeon found = mod(ctx).getRegistry().getDungeon(id(ctx)).orElse(null);
        if (found == null) fail(ctx, "unknown", id(ctx).toString());
        return found;
    }

    private static Component link(NamespacedId id) {
        String command = "/storynpcs dungeon info " + id;
        return Component.literal(id.toString()).withStyle(style -> style.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command))));
    }

    /** What the short words for places mean for whoever types. */
    private static DungeonPath.Places places(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null || !DungeonLand.isDungeon(player.level())) return DungeonPath.Places.NONE;
        BlockPos corner = DungeonLand.cornerNear(player.getX(), player.getZ());
        Vec3 back = Vec3.atLowerCornerOf(corner).reverse();
        EventPoint looking = null;
        HitResult hit = player.pick(SIGHT, 1, false);
        if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos at = block.getBlockPos().subtract(corner);
            looking = new EventPoint(at.getX(), at.getY(), at.getZ());
        }
        // Whatever opens or closes is as high as it was marked: a gate has a floor and a ceiling around it.
        boolean exact = path(ctx).contains("opens");
        RegionArea marked = RegionWandItem.mark(RegionWandItem.held(player)).filter(mark -> mark.second() != null
                        && mark.dimension().equals(player.level().dimension().location().toString()))
                .map(mark -> exact ? box(mark.first(), mark.second()) : mark.area().orElseThrow())
                .map(area -> new RegionArea(area.x1() - corner.getX(), area.y1(), area.z1() - corner.getZ(),
                        area.x2() - corner.getX(), area.y2(), area.z2() - corner.getZ())).orElse(null);
        return new DungeonPath.Places(Workshop.spot(player.position().add(back), player.getYRot()), looking, marked);
    }

    private static RegionArea box(BlockPos one, BlockPos other) {
        return new RegionArea(one.getX(), one.getY(), one.getZ(), other.getX(), other.getY(), other.getZ());
    }

    // ---- players ----

    private static int answer(CommandContext<CommandSourceStack> ctx, boolean comes) throws CommandSyntaxException {
        return dungeons(ctx).answer(ctx.getSource().getPlayerOrException(), comes) ? 1 : fail(ctx, "nobody_asked");
    }

    private static int leave(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return dungeons(ctx).leave(ctx.getSource().getPlayerOrException()) ? 1 : fail(ctx, "not_in_one");
    }

    private static int goBackIn(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return dungeons(ctx).goBackIn(ctx.getSource().getPlayerOrException()) ? 1 : fail(ctx, "nothing_to_return_to");
    }

    // ---- looking ----

    private static int list(CommandContext<CommandSourceStack> ctx) {
        List<Dungeon> all = mod(ctx).getRegistry().getAllDungeons().stream()
                .sorted(Comparator.comparing(Dungeon::getName, String.CASE_INSENSITIVE_ORDER)).toList();
        if (all.isEmpty()) return fail(ctx, "none");
        if (!ServerSettings.DUNGEONS_ENABLED.get()) say(ctx, "turned_off");
        all.forEach(dungeon -> row(ctx, dungeon));
        return all.size();
    }

    private static void row(CommandContext<CommandSourceStack> ctx, Dungeon dungeon) {
        say(ctx, !dungeon.isEnabled() ? "row_off" : dungeons(ctx).hasBuilding(dungeon.getId()) ? "row" : "row_not_built",
                dungeon.getName(), link(dungeon.getId()), dungeon.getMinPlayers(), dungeon.getMaxPlayers());
    }

    private static int info(CommandContext<CommandSourceStack> ctx) {
        Dungeon dungeon = find(ctx);
        if (dungeon == null) return 0;
        row(ctx, dungeon);
        for (int i = 0; i < dungeon.getRooms().size(); i++) {
            DungeonRoom room = dungeon.getRooms().get(i);
            String enemies = String.join(", ", room.getEnemies().stream()
                    .map(squad -> squad.getCount() + " x " + squad.getId()).toList());
            say(ctx, "room", i + 1, room.getName(), room.getGoal().name().toLowerCase(Locale.ROOT), enemies);
        }
        if (!dungeon.getPeople().isEmpty()) say(ctx, "people", dungeon.getPeople().size());
        for (DungeonDifficulty one : dungeon.getDifficulties()) {
            say(ctx, "difficulty", one.shownName(), one.getKey(), one.getHealthPercent(), one.getDamagePercent(),
                    one.getMinutes() == 0 ? "-" : one.getMinutes(), one.getLives() == 0 ? "-" : one.getLives());
        }
        if (dungeon.getChests() > 0) {
            say(ctx, "chests." + dungeon.getReset().name().toLowerCase(Locale.ROOT), dungeon.getChests());
        }
        dungeons(ctx).workshop().hints(dungeon).forEach(hint ->
                ctx.getSource().sendSuccess(() -> hint.copy().withStyle(ChatFormatting.YELLOW), false));
        String id = dungeon.getId().toString();
        if (ctx.getSource().isPlayer()) {
            ctx.getSource().sendSuccess(() -> Workshop.button("build", "/storynpcs dungeon build " + id).append(" ")
                    .append(Workshop.button("settings", "/storynpcs dungeon edit " + id)).append(" ")
                    .append(Workshop.button("try", "/storynpcs dungeon try " + id)), false);
        }
        return 1;
    }

    private static int status(CommandContext<CommandSourceStack> ctx) {
        var running = dungeons(ctx).running();
        for (var one : running) {
            var server = ctx.getSource().getServer();
            String names = String.join(", ", one.members().stream().map(server.getPlayerList()::getPlayer)
                    .filter(java.util.Objects::nonNull).map(ServerPlayer::getScoreboardName).toList());
            say(ctx, "running", one.line(), names);
        }
        var waiting = dungeons(ctx).waiting();
        for (Component line : waiting) say(ctx, "waiting", line);
        for (Dungeon dungeon : mod(ctx).getRegistry().getAllDungeons()) {
            if (dungeons(ctx).workshop().isOpen(dungeon.getId())) say(ctx, "site", dungeon.getName(), link(dungeon.getId()));
        }
        if (running.isEmpty() && waiting.isEmpty()) say(ctx, "nobody_plays");
        return running.size();
    }

    private static int where(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        if (!DungeonLand.isDungeon(player.level())) return fail(ctx, "not_in_one");
        BlockPos corner = DungeonLand.cornerNear(player.getX(), player.getZ());
        var at = Workshop.spot(player.position().subtract(Vec3.atLowerCornerOf(corner)), player.getYRot());
        say(ctx, "where", at.x(), at.y(), at.z(), (int) at.yaw());
        return 1;
    }

    // ---- by hand ----

    private static int open(CommandContext<CommandSourceStack> ctx, String target, Collection<ServerPlayer> players) {
        int opened = (int) players.stream().filter(player -> dungeons(ctx).open(player, target)).count();
        return opened == 0 ? 0 : done(ctx, "opened", opened);
    }

    private static int tryOut(CommandContext<CommandSourceStack> ctx, String difficulty) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        Dungeon dungeon = find(ctx);
        if (dungeon == null) return 0;
        String key = difficulty == null ? dungeon.getDifficulties().getFirst().getKey() : difficulty;
        if (dungeon.numberOf(key) < 0) return fail(ctx, "no_difficulty", key);
        Optional<Component> problem = dungeons(ctx).tryOut(player, dungeon, key);
        return problem.map(why -> fail(ctx, why)).orElseGet(() -> done(ctx, "trying", dungeon.getName()));
    }

    private static int end(CommandContext<CommandSourceStack> ctx, EventState.Result result) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(ctx, "player");
        return dungeons(ctx).end(player, result) ? done(ctx, "ended", player.getDisplayName())
                : fail(ctx, "plays_nothing", player.getDisplayName());
    }

    private static int skip(CommandContext<CommandSourceStack> ctx, ServerPlayer player) {
        return dungeons(ctx).skipRoom(player) ? done(ctx, "skipped", player.getDisplayName())
                : fail(ctx, "plays_nothing", player.getDisplayName());
    }

    private static int goTo(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(ctx, "player");
        return dungeons(ctx).goTo(ctx.getSource().getPlayerOrException(), player) ? 1
                : fail(ctx, "plays_nothing", player.getDisplayName());
    }

    private static int reset(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        Dungeon dungeon = find(ctx);
        if (dungeon == null) return 0;
        int changed = 0;
        for (ServerPlayer player : EntityArgument.getPlayers(ctx, "players")) {
            if (mod(ctx).getApplicationService().forgetDungeon(player.getUUID(), dungeon.getId())) changed++;
        }
        return changed == 0 ? fail(ctx, "nothing_to_reset", dungeon.getName()) : done(ctx, "reset", dungeon.getName(), changed);
    }

    // ---- the building ----

    private static Dungeon named(CommandContext<CommandSourceStack> ctx) {
        String name = StringArgumentType.getString(ctx, "name").trim();
        if (name.isEmpty() || name.length() > Dungeon.MAX_NAME) {
            fail(ctx, "bad_name", Dungeon.MAX_NAME);
            return null;
        }
        return new Dungeon(EntryIds.forName(name, "dungeon", taken -> mod(ctx).getRegistry().getDungeon(taken).isPresent()), name);
    }

    /** One that works at once, to change from there. */
    private static int createDungeon(CommandContext<CommandSourceStack> ctx) {
        Dungeon dungeon = named(ctx);
        return dungeon == null ? 0 : create(ctx, dungeon, Workshop.startSmall(dungeon));
    }

    private static int create(CommandContext<CommandSourceStack> ctx, Dungeon dungeon, Building building) {
        Optional<Component> problem = dungeons(ctx).workshop().write(dungeon, building, saver(ctx));
        if (problem.isPresent()) return fail(ctx, problem.get());
        String id = dungeon.getId().toString();
        return done(ctx, "created", dungeon.getName(), link(dungeon.getId()),
                Workshop.button("build", "/storynpcs dungeon build " + id),
                Workshop.button("settings", "/storynpcs dungeon edit " + id),
                Workshop.button("try", "/storynpcs dungeon try " + id));
    }

    private static int captureMarked(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        var mark = RegionWandItem.mark(RegionWandItem.held(player)).filter(one -> one.second() != null
                && one.dimension().equals(player.level().dimension().location().toString())).orElse(null);
        return mark == null ? fail(ctx, "nothing_marked") : capture(ctx, box(mark.first(), mark.second()));
    }

    private static int capture(CommandContext<CommandSourceStack> ctx, RegionArea box) {
        Dungeon dungeon = named(ctx);
        if (dungeon == null) return 0;
        Building building;
        try {
            building = Workshop.startFrom(dungeon, ctx.getSource().getLevel(), box, ctx.getSource().getPosition(),
                    ctx.getSource().getRotation().y);
        } catch (IllegalArgumentException | IOException wrong) {
            return fail(ctx, "not_saved", String.valueOf(wrong.getMessage()));
        }
        return create(ctx, dungeon, building);
    }

    private static int build(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        Dungeon dungeon = find(ctx);
        if (dungeon == null) return 0;
        return dungeons(ctx).workshop().visit(player, dungeon).map(why -> fail(ctx, why)).orElse(1);
    }

    /** The dungeon that is built where the player stands; null when there is none. */
    private static NamespacedId siteHere(CommandContext<CommandSourceStack> ctx) {
        return dungeons(ctx).workshop().dungeonAt(ctx.getSource().getLevel(), BlockPos.containing(ctx.getSource().getPosition()))
                .orElse(null);
    }

    private static int saveBuilding(CommandContext<CommandSourceStack> ctx, NamespacedId id, boolean closes) {
        if (id == null) return fail(ctx, "no_site_here");
        return dungeons(ctx).workshop().save(ctx.getSource().getServer(), id, saver(ctx), closes, ctx.getSource().getPlayer())
                .map(why -> fail(ctx, why)).orElse(1);
    }

    private static int askClose(CommandContext<CommandSourceStack> ctx) {
        Dungeon dungeon = find(ctx);
        if (dungeon == null) return 0;
        if (!dungeons(ctx).workshop().isOpen(dungeon.getId())) return fail(ctx, "no_site", dungeon.getName());
        String command = "/storynpcs dungeon close " + dungeon.getId();
        say(ctx, "close", dungeon.getName(), Workshop.button("save_and_close", command + " save"),
                Workshop.button("discard", command + " discard"));
        return 1;
    }

    private static int discard(CommandContext<CommandSourceStack> ctx) {
        return dungeons(ctx).workshop().discard(ctx.getSource().getServer(), id(ctx)) ? done(ctx, "discarded", id(ctx).toString())
                : fail(ctx, "no_site", id(ctx).toString());
    }

    // ---- the file ----

    private static int openNew(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        WorldEditor.openDungeon(ctx.getSource().getPlayerOrException(), mod(ctx), null);
        return 1;
    }

    private static int openEditor(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        if (find(ctx) == null) return 0;
        WorldEditor.openDungeon(player, mod(ctx), id(ctx));
        return 1;
    }

    private static int enable(CommandContext<CommandSourceStack> ctx, boolean on) {
        Dungeon dungeon = find(ctx);
        if (dungeon == null) return 0;
        Dungeon changed = DungeonPath.set(dungeon, "enabled", String.valueOf(on), DungeonPath.Places.NONE);
        return save(ctx, changed) ? done(ctx, on ? "enabled" : "disabled", dungeon.getName()) : 0;
    }

    private static int edit(CommandContext<CommandSourceStack> ctx, UnaryOperator<Dungeon> change) {
        Dungeon dungeon = find(ctx);
        if (dungeon == null) return 0;
        Dungeon changed;
        try {
            changed = change.apply(dungeon);
        } catch (IllegalArgumentException wrong) {
            return fail(ctx, "not_saved", String.valueOf(wrong.getMessage()));
        }
        if (!dungeon.getId().equals(changed.getId())) return fail(ctx, "keeps_id");
        return save(ctx, changed) ? done(ctx, "changed", dungeon.getName(), path(ctx)) : 0;
    }

    private static boolean save(CommandContext<CommandSourceStack> ctx, Dungeon dungeon) {
        Optional<Component> problem = saver(ctx).save(dungeon);
        problem.ifPresent(ctx.getSource()::sendFailure);
        return problem.isEmpty();
    }

    private static Workshop.Saver saver(CommandContext<CommandSourceStack> ctx) {
        return dungeon -> {
            Dungeon before = mod(ctx).getRegistry().getDungeon(dungeon.getId()).orElse(null);
            if (!Right.ADMIN.has(ctx.getSource()) && ContentCommands.addsAny(before, dungeon)) {
                return Optional.of(PlayerText.of(KEY + "commands_need_admin", Right.ADMIN.nodeName()));
            }
            var service = mod(ctx).getApplicationService();
            var result = service.saveDungeon(
                    StoryNpcsCommands.commandMutationRequest(ctx, service, "dungeon", "replace", dungeon.getId()), dungeon);
            return result.applied() ? Optional.empty() : Optional.of(PlayerText.of(KEY + "not_saved", result.formatReport(5)));
        };
    }

    private static int delete(CommandContext<CommandSourceStack> ctx) {
        Dungeon dungeon = find(ctx);
        if (dungeon == null) return 0;
        var service = mod(ctx).getApplicationService();
        var result = service.deleteDungeon(
                StoryNpcsCommands.commandMutationRequest(ctx, service, "dungeon", "delete", dungeon.getId()));
        if (!result.applied()) return fail(ctx, "not_saved", result.formatReport(5));
        dungeons(ctx).forget(ctx.getSource().getServer(), dungeon.getId());
        return done(ctx, "deleted", dungeon.getName());
    }
}
