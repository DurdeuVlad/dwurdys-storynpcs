package com.storynpcs.zone;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.permission.Right;
import net.minecraft.ChatFormatting;
import net.minecraft.util.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.LevelData;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import static com.storynpcs.zone.Zones.text;

/** {@code /storynpcs zone}: put a finished place into the world, take it away again, or save one. */
public final class ZoneCommands {

    private static final SuggestionProvider<CommandSourceStack> FILES = (ctx, builder) ->
            SharedSuggestionProvider.suggest(zones(ctx).store().list(ctx.getSource().getServer()), builder);
    private static final SuggestionProvider<CommandSourceStack> PLACED = (ctx, builder) ->
            SharedSuggestionProvider.suggest(zones(ctx).all(ctx.getSource().getServer()).stream().map(PlacedZone::name), builder);

    private ZoneCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("zone").requires(Right.ZONES::has)
                .executes(ZoneCommands::list)
                .then(Commands.literal("list").executes(ZoneCommands::list))
                .then(Commands.literal("info").then(zoneFile().executes(ZoneCommands::info)))
                .then(Commands.literal("find").then(zoneFile().executes(ZoneCommands::find)))
                .then(Commands.literal("place").then(place()))
                .then(Commands.literal("goto").then(placedZone().executes(ZoneCommands::go)))
                .then(Commands.literal("spawn").then(placedZone().executes(ZoneCommands::makeSpawn)))
                .then(Commands.literal("remove").then(placedZone().executes(ctx -> remove(ctx, false))
                        .then(Commands.literal("confirm").executes(ctx -> remove(ctx, true)))))
                .then(Commands.literal("save").then(Commands.argument("name", StringArgumentType.word())
                        .then(Commands.argument("from", BlockPosArgument.blockPos())
                                .then(Commands.argument("to", BlockPosArgument.blockPos())
                                        .executes(ctx -> save(ctx, false))
                                        .then(Commands.literal("replace").executes(ctx -> save(ctx, true)))))));
    }

    private static ArgumentBuilder<CommandSourceStack, ?> zoneFile() {
        return Commands.argument("zone", StringArgumentType.word()).suggests(FILES);
    }

    private static ArgumentBuilder<CommandSourceStack, ?> placedZone() {
        return Commands.argument("name", StringArgumentType.word()).suggests(PLACED);
    }

    /** {@code place <zone> [<pos> [north|east|south|west]] [as <name>] [anyway]} */
    private static ArgumentBuilder<CommandSourceStack, ?> place() {
        var position = Commands.argument("pos", BlockPosArgument.blockPos());
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            position.then(ending(Commands.literal(direction.getName()), true, direction));
        }
        return ending(zoneFile(), false, null).then(ending(position, true, null));
    }

    private static ArgumentBuilder<CommandSourceStack, ?> ending(ArgumentBuilder<CommandSourceStack, ?> start,
                                                                 boolean hasPos, Direction facing) {
        return start.executes(ctx -> place(ctx, hasPos, facing, null, false))
                .then(Commands.literal("anyway").executes(ctx -> place(ctx, hasPos, facing, null, true)))
                .then(Commands.literal("as").then(Commands.argument("name", StringArgumentType.word())
                        .executes(ctx -> place(ctx, hasPos, facing, StringArgumentType.getString(ctx, "name"), false))
                        .then(Commands.literal("anyway").executes(ctx ->
                                place(ctx, hasPos, facing, StringArgumentType.getString(ctx, "name"), true)))));
    }

    // ---- words ----

    private static Zones zones(CommandContext<CommandSourceStack> ctx) { return mod(ctx).getZones(); }

    private static StoryNpcs mod(CommandContext<CommandSourceStack> ctx) {
        return StoryNpcsAccess.require(ctx.getSource().getLevel());
    }

    private static void say(CommandContext<CommandSourceStack> ctx, Component message) {
        ctx.getSource().sendSuccess(() -> message, false);
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, Component reason) {
        ctx.getSource().sendFailure(reason);
        return 0;
    }

    /** Runs the command at a click, with the command itself as the hint. */
    static MutableComponent button(String key, String command) { return button(key, command, new ClickEvent.RunCommand(command)); }

    private static MutableComponent button(String key, String command, ClickEvent click) {
        return Component.literal("[").append(text("button." + key)).append("]").withStyle(style -> style
                .withColor(ChatFormatting.GREEN).withClickEvent(click)
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(command))));
    }

    static String placeCommand(String zone, BlockPos feet, String facing, String as) {
        return "/storynpcs zone place " + zone + " " + feet.getX() + " " + feet.getY() + " " + feet.getZ()
                + " " + facing + (as == null ? "" : " as " + as);
    }

    static Component finished(PlacedZone zone, int people) {
        MutableComponent message = text("finished", zone.shownName(), zone.name(), people).append("\n")
                .append(button("goto", "/storynpcs zone goto " + zone.name()));
        if (zone.dimension().equals(Level.OVERWORLD.identifier().toString())) {
            message.append(" ").append(button("spawn", "/storynpcs zone spawn " + zone.name()));
        }
        return message.append(" ").append(button("remove", "/storynpcs zone remove " + zone.name()));
    }

    static Component saved(String name, Path file, int people, int definitions) {
        return text("saved", name, people, definitions, file.toString()).append("\n")
                .append(button("info", "/storynpcs zone info " + name));
    }

    // ---- looking ----

    private static int list(CommandContext<CommandSourceStack> ctx) {
        var source = ctx.getSource();
        List<String> files = zones(ctx).store().list(source.getServer());
        say(ctx, text(files.isEmpty() ? "list.none" : "list"));
        for (String name : files) {
            say(ctx, Component.literal(" - " + name + " ").append(button("info", "/storynpcs zone info " + name))
                    .append(" ").append(button("find", "/storynpcs zone find " + name)));
        }
        var placed = zones(ctx).all(source.getServer());
        if (!placed.isEmpty()) say(ctx, text("list.placed"));
        for (PlacedZone zone : placed) {
            say(ctx, Component.literal(" - ").append(text("list.placed_at", zone.name(), zone.shownName(),
                            (int) zone.arrival().x(), (int) zone.arrival().y(), (int) zone.arrival().z(), zone.dimension()))
                    .append(" ").append(button("goto", "/storynpcs zone goto " + zone.name())));
        }
        return files.size();
    }

    /** The zone somebody named, or null after telling them what is wrong with it. */
    private static ZoneFile load(CommandContext<CommandSourceStack> ctx) {
        String name = StringArgumentType.getString(ctx, "zone");
        try {
            var zone = zones(ctx).store().load(ctx.getSource().getServer(), name);
            if (zone.isPresent()) return zone.get();
            fail(ctx, text("unknown", name));
        } catch (IOException | RuntimeException e) {
            StoryNpcs.LOGGER.warn("The zone {} cannot be read", name, e);
            fail(ctx, text("unreadable", name, ZoneFile.firstLine(e)));
        }
        return null;
    }

    private static int info(CommandContext<CommandSourceStack> ctx) {
        ZoneFile zone = load(ctx);
        if (zone == null) return 0;
        ZoneContents contents;
        try {
            contents = ZoneContents.of(zone);
        } catch (IOException e) {
            return fail(ctx, text("unreadable", zone.name(), ZoneFile.firstLine(e)));
        }
        var manifest = zone.manifest();
        say(ctx, Component.literal(zone.shownName()).withStyle(ChatFormatting.GOLD));
        if (!manifest.description().isEmpty()) say(ctx, Component.literal(manifest.description()));
        if (!manifest.author().isEmpty()) say(ctx, text("info.author", manifest.author()));
        say(ctx, text("info.size", zone.blocks().width(), zone.blocks().length(), zone.blocks().height(), manifest.people().size()));
        Map<String, Integer> counts = new TreeMap<>();
        contents.definitions().forEach(one -> counts.merge(one.type(), 1, Integer::sum));
        if (!contents.skins().isEmpty()) counts.put("skins", contents.skins().size());
        say(ctx, text("info.brings", String.join(", ", counts.entrySet().stream()
                .map(one -> one.getValue() + " " + one.getKey()).toList())));
        if (canDoAnything(zone, contents)) say(ctx, text("info.commands").withStyle(ChatFormatting.YELLOW));
        say(ctx, button("find", "/storynpcs zone find " + zone.name()).append(" ")
                .append(button("place", "/storynpcs zone place " + zone.name())));
        return 1;
    }

    /** Scripts and commands from a stranger's file have the rights of the server. */
    private static boolean canDoAnything(ZoneFile zone, ZoneContents contents) {
        return zone.files().entrySet().stream().anyMatch(file -> file.getKey().startsWith(ZoneFile.DEFINITIONS + "scripts/")
                || file.getKey().startsWith(ZoneFile.DEFINITIONS) && !ZoneFile.Parts.isBuilding(file.getKey())
                && new String(file.getValue(), StandardCharsets.UTF_8).toUpperCase(java.util.Locale.ROOT).contains("COMMAND"))
                || Stream.concat(Stream.of(zone.blocks()), contents.buildingBlocks()).anyMatch(blocks ->
                        blocks.palette().stream().anyMatch(block -> block.contains("command_block")));
    }

    private static int find(CommandContext<CommandSourceStack> ctx) {
        ZoneFile zone = load(ctx);
        if (zone == null) return 0;
        var source = ctx.getSource();
        ServerLevel level = source.getLevel();
        if (level.dimensionType().hasCeiling()) return fail(ctx, text("find.ceiling"));
        String dimension = level.dimension().identifier().toString();
        List<ZoneFrame> taken = zones(ctx).notHere(source.getServer(), dimension);
        BlockPos from = BlockPos.containing(source.getPosition());
        say(ctx, text("find.looking", zone.shownName()));
        CompletableFuture.supplyAsync(() -> ZoneSearch.find(level, zone, from, taken), Util.backgroundExecutor())
                .whenCompleteAsync((found, error) -> {
                    if (error != null) {
                        StoryNpcs.LOGGER.error("No place could be looked for", error);
                        source.sendFailure(text("failed", zone.name(), String.valueOf(error.getMessage())));
                    } else if (found.isEmpty()) {
                        source.sendFailure(text("find.nothing", zone.shownName()));
                    } else {
                        BlockPos feet = found.get().feet();
                        int blocks = (int) Math.sqrt(from.distToLowCornerSqr(feet.getX(), from.getY(), feet.getZ()));
                        String facing = Direction.fromYRot(zone.manifest().arrival().yaw()).getName();
                        String look = "/execute in " + dimension + " run tp @s " + feet.getX() + " "
                                + (feet.getY() + 12) + " " + feet.getZ();
                        source.sendSuccess(() -> text("find.found", feet.getX(), feet.getY(), feet.getZ(), blocks,
                                found.get().spread()).append("\n")
                                .append(button("look", look, new ClickEvent.SuggestCommand(look))).append(" ")
                                .append(button("place", placeCommand(zone.name(), feet, facing, null))), false);
                    }
                }, source.getServer());
        return 1;
    }

    // ---- building and taking away ----

    private static int place(CommandContext<CommandSourceStack> ctx, boolean hasPos, Direction facing, String as,
                             boolean anyway) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var source = ctx.getSource();
        if (!hasPos && source.getEntity() == null) return fail(ctx, text("where"));
        if (as != null && !as.matches("[a-z0-9_]{1,40}")) return fail(ctx, text("bad_name", as));
        ZoneFile zone = load(ctx);
        if (zone == null) return 0;
        BlockPos feet = hasPos ? BlockPosArgument.getBlockPos(ctx, "pos") : BlockPos.containing(source.getPosition());
        float arrival = zone.manifest().arrival().yaw();
        float wanted = facing != null ? facing.toYRot() : source.getEntity() != null ? source.getRotation().y : arrival;
        int turns = Math.floorMod(Math.round((wanted - arrival) / 90.0F), 4);
        try {
            zones(ctx).build(source, new ZoneBuilding.Order(zone, as, feet, !hasPos, turns, anyway));
        } catch (ZoneJob.Refused refused) {
            return fail(ctx, refused.reason());
        }
        say(ctx, text("looking", zone.shownName()));
        return 1;
    }

    /** The placed zone somebody named, or null after telling them that there is none. */
    private static PlacedZone placed(CommandContext<CommandSourceStack> ctx) {
        String name = StringArgumentType.getString(ctx, "name");
        PlacedZone zone = zones(ctx).get(ctx.getSource().getServer(), name).orElse(null);
        if (zone == null) fail(ctx, text("not_placed", name));
        return zone;
    }

    private static int go(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        PlacedZone zone = placed(ctx);
        if (zone == null) return 0;
        ServerLevel level = Zones.levelOf(ctx.getSource().getServer(), zone);
        if (level == null) return fail(ctx, text("no_dimension", zone.shownName(), zone.dimension()));
        var to = zone.arrival();
        ctx.getSource().getPlayerOrException().teleportTo(level, to.x(), to.y(), to.z(), java.util.Set.of(), to.yaw(), 0.0F, true);
        return 1;
    }

    /** New players would otherwise be scattered up to ten blocks around, on roofs as well. */
    private static int makeSpawn(CommandContext<CommandSourceStack> ctx) {
        PlacedZone zone = placed(ctx);
        if (zone == null) return 0;
        ServerLevel level = Zones.levelOf(ctx.getSource().getServer(), zone);
        if (level == null || level.dimension() != Level.OVERWORLD) return fail(ctx, text("spawn.overworld"));
        var to = zone.arrival();
        level.setRespawnData(LevelData.RespawnData.of(level.dimension(),
                BlockPos.containing(to.x(), to.y(), to.z()), to.yaw(), 0.0F));
        level.getGameRules().set(GameRules.RESPAWN_RADIUS, 0, level.getServer());
        ctx.getSource().sendSuccess(() -> text("spawn.done", zone.shownName()), true);
        return 1;
    }

    private static int remove(CommandContext<CommandSourceStack> ctx, boolean confirmed) {
        PlacedZone zone = placed(ctx);
        if (zone == null) return 0;
        if (!confirmed) {
            say(ctx, text("remove.sure", zone.shownName()).append("\n")
                    .append(button("remove_now", "/storynpcs zone remove " + zone.name() + " confirm")));
            return 1;
        }
        try {
            zones(ctx).takeAway(ctx.getSource(), zone);
        } catch (ZoneJob.Refused refused) {
            return fail(ctx, refused.reason());
        }
        say(ctx, text("leaving", zone.shownName()));
        return 1;
    }

    // ---- saving ----

    private static int save(CommandContext<CommandSourceStack> ctx, boolean replace)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        String name = StringArgumentType.getString(ctx, "name");
        if (!name.matches("[a-z0-9_]{1,40}")) return fail(ctx, text("bad_name", name));
        Zones zones = zones(ctx);
        var source = ctx.getSource();
        if (!replace && zones.store().list(source.getServer()).contains(name)) {
            return fail(ctx, text("save.exists", name));
        }
        try {
            zones.save(new ZoneSaving(mod(ctx), zones.store(), source, name,
                    BlockPosArgument.getBlockPos(ctx, "from"), BlockPosArgument.getBlockPos(ctx, "to")));
        } catch (ZoneJob.Refused refused) {
            return fail(ctx, refused.reason());
        }
        say(ctx, text("saving", name));
        return 1;
    }
}
