package com.storynpcs.command;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.region.Region;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.region.RegionRule;
import com.storynpcs.editor.world.EntryIds;
import com.storynpcs.item.RegionWandItem;
import com.storynpcs.item.StoryNpcsItems;
import com.storynpcs.network.WorldEditor;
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
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/** {@code /storynpcs region}: named parts of the world. */
final class RegionCommands {

    private static final String KEY = "command.storynpcs.region.";
    private static final ObjectMapper JSON = new ObjectMapper();

    private enum FieldKind { TEXT, NUMBER, YES_NO, COLOR }

    /** What {@code set} can change; areas, rules and conditions have commands of their own or the editor. */
    private static final Map<String, FieldKind> FIELDS = new TreeMap<>(Map.ofEntries(
            Map.entry("name", FieldKind.TEXT), Map.entry("subtitle", FieldKind.TEXT),
            Map.entry("color", FieldKind.COLOR), Map.entry("enabled", FieldKind.YES_NO),
            Map.entry("dimension", FieldKind.TEXT), Map.entry("wholeDimension", FieldKind.YES_NO),
            Map.entry("priority", FieldKind.NUMBER), Map.entry("minLevel", FieldKind.NUMBER),
            Map.entry("maxLevel", FieldKind.NUMBER), Map.entry("showName", FieldKind.YES_NO),
            Map.entry("enterMessage", FieldKind.TEXT), Map.entry("leaveMessage", FieldKind.TEXT),
            Map.entry("enterSound", FieldKind.TEXT), Map.entry("music", FieldKind.TEXT),
            Map.entry("discoverable", FieldKind.YES_NO), Map.entry("foundXp", FieldKind.NUMBER),
            Map.entry("enterLevel", FieldKind.NUMBER), Map.entry("closedMessage", FieldKind.TEXT)));

    private static final SuggestionProvider<CommandSourceStack> REGIONS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(mod(ctx).getRegistry().getAllRegions().stream()
                    .map(region -> region.getId().toString()), builder);

    private RegionCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> create() {
        return Commands.literal("region").requires(Right.REGIONS::has)
                .then(Commands.literal("list").executes(RegionCommands::list))
                .then(Commands.literal("here").executes(RegionCommands::here))
                .then(Commands.literal("info").then(region().executes(RegionCommands::info)))
                .then(Commands.literal("wand").executes(RegionCommands::wand)
                        .then(Commands.literal("height")
                                .then(Commands.literal("whole").executes(ctx -> height(ctx, true)))
                                .then(Commands.literal("exact").executes(ctx -> height(ctx, false)))))
                .then(Commands.literal("new").executes(RegionCommands::openNew))
                .then(Commands.literal("create").then(Commands.argument("from", BlockPosArgument.blockPos())
                        .then(Commands.argument("to", BlockPosArgument.blockPos())
                                .then(Commands.argument("name", StringArgumentType.greedyString())
                                        .executes(RegionCommands::createRegion)))))
                .then(Commands.literal("edit").then(region().executes(RegionCommands::edit)))
                .then(Commands.literal("tp").then(region().executes(RegionCommands::teleport)))
                .then(Commands.literal("delete").then(region().executes(RegionCommands::delete)))
                .then(Commands.literal("area").then(region()
                        .then(Commands.literal("add").executes(RegionCommands::addMarked)
                                .then(Commands.argument("from", BlockPosArgument.blockPos())
                                        .then(Commands.argument("to", BlockPosArgument.blockPos())
                                                .executes(ctx -> addArea(ctx, area(ctx))))))
                        .then(Commands.literal("remove").then(Commands.argument("number",
                                IntegerArgumentType.integer(1, Region.MAX_AREAS)).executes(RegionCommands::removeArea)))))
                .then(Commands.literal("set").then(region().then(Commands.argument("field", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(FIELDS.keySet(), builder))
                        .executes(ctx -> set(ctx, ""))
                        .then(Commands.argument("value", StringArgumentType.greedyString())
                                .executes(ctx -> set(ctx, StringArgumentType.getString(ctx, "value")))))))
                .then(Commands.literal("rule").then(region().then(rules())))
                .then(Commands.literal("forget").then(Commands.argument("player", EntityArgument.player())
                        .executes(ctx -> forget(ctx, null))
                        .then(region().executes(ctx -> forget(ctx, id(ctx))))))
                .then(Commands.literal("bypass")
                        .then(Commands.literal("on").executes(ctx -> bypass(ctx, true)))
                        .then(Commands.literal("off").executes(ctx -> bypass(ctx, false))));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, net.minecraft.resources.ResourceLocation> region() {
        return Commands.argument("region_id", ResourceLocationArgument.id()).suggests(REGIONS);
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> rules() {
        var rule = Commands.argument("rule", StringArgumentType.word()).suggests((ctx, builder) ->
                SharedSuggestionProvider.suggest(Arrays.stream(RegionRule.values()).map(RegionRule::key), builder));
        return rule.then(Commands.literal("allow").executes(ctx -> rule(ctx, RegionRule.Decision.ALLOW)))
                .then(Commands.literal("deny").executes(ctx -> rule(ctx, RegionRule.Decision.DENY)))
                .then(Commands.literal("default").executes(ctx -> rule(ctx, null)));
    }

    // ---- helpers ----

    private static StoryNpcs mod(CommandContext<CommandSourceStack> ctx) {
        return StoryNpcsAccess.require(ctx.getSource().getLevel());
    }

    private static NamespacedId id(CommandContext<CommandSourceStack> ctx) {
        return NamespacedId.of(ResourceLocationArgument.getId(ctx, "region_id").toString());
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendFailure(PlayerText.of(KEY + key, args));
        return 0;
    }

    private static int done(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + key, args), true);
        return 1;
    }

    private static Region find(CommandContext<CommandSourceStack> ctx) {
        Region found = mod(ctx).getRegistry().getRegion(id(ctx)).orElse(null);
        if (found == null) fail(ctx, "unknown", id(ctx).toString());
        return found;
    }

    private static RegionArea area(CommandContext<CommandSourceStack> ctx) {
        BlockPos from = BlockPosArgument.getBlockPos(ctx, "from");
        BlockPos to = BlockPosArgument.getBlockPos(ctx, "to");
        return new RegionArea(from.getX(), from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ());
    }

    private static ObjectNode tree(Region region) { return JSON.valueToTree(region); }

    private static boolean save(CommandContext<CommandSourceStack> ctx, Region region) {
        var service = mod(ctx).getApplicationService();
        var result = service.saveRegion(
                StoryNpcsCommands.commandMutationRequest(ctx, service, "region", "replace", region.getId()), region);
        if (!result.applied()) fail(ctx, "not_saved", result.formatReport(5));
        return result.applied();
    }

    /** Changes a copy, so that a refused change leaves the region as it was. */
    private static boolean change(CommandContext<CommandSourceStack> ctx, Region region, Consumer<ObjectNode> change) {
        ObjectNode tree = tree(region);
        try {
            change.accept(tree);
            return save(ctx, JSON.treeToValue(tree, Region.class));
        } catch (JsonProcessingException | IllegalArgumentException e) {
            Throwable reason = e.getCause() instanceof IllegalArgumentException ? e.getCause() : e;
            String text = reason instanceof JsonProcessingException json ? json.getOriginalMessage() : reason.getMessage();
            fail(ctx, "not_saved", String.valueOf(text));
            return false;
        }
    }

    private static MutableComponent link(String text, String command, Object... hover) {
        return Component.literal(text).withStyle(style -> style.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command))));
    }

    // ---- looking ----

    private static int list(CommandContext<CommandSourceStack> ctx) {
        List<Region> all = new ArrayList<>(mod(ctx).getRegistry().getAllRegions());
        if (all.isEmpty()) return fail(ctx, "none");
        all.sort(java.util.Comparator.comparing(region -> region.getId().toString()));
        all.forEach(region -> row(ctx, region));
        return all.size();
    }

    private static void row(CommandContext<CommandSourceStack> ctx, Region region) {
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + (region.isEnabled() ? "row" : "row_off"),
                region.getName(), link(region.getId().toString(), "/storynpcs region info " + region.getId()),
                levels(region)), false);
    }

    private static Component levels(Region region) {
        return region.getLevels().<Component>map(levels -> levels.min() == levels.max()
                        ? PlayerText.of(KEY + "level", levels.min())
                        : PlayerText.of(KEY + "levels", levels.min(), levels.max()))
                .orElseGet(() -> PlayerText.of(KEY + "no_levels"));
    }

    private static int here(CommandContext<CommandSourceStack> ctx) {
        BlockPos place = BlockPos.containing(ctx.getSource().getPosition());
        var level = ctx.getSource().getLevel();
        List<Region> here = mod(ctx).getRegions().at(level, place);
        if (here.isEmpty()) return fail(ctx, ServerSettings.REGIONS_ENABLED.get() ? "nothing_here" : "turned_off");
        here.forEach(region -> row(ctx, region));
        for (RegionRule rule : RegionRule.values()) {
            mod(ctx).getRegions().forbidding(level, place, rule).ifPresent(region -> ctx.getSource().sendSuccess(
                    () -> PlayerText.of(KEY + "forbids", PlayerText.of(KEY + "rule_name." + rule.key()),
                            region.getName()), false));
        }
        if (ctx.getSource().getEntity() instanceof ServerPlayer player && mod(ctx).getRegions().isFree(player)) {
            ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "you_are_free",
                    link("/storynpcs region bypass off", "/storynpcs region bypass off")), false);
        }
        return here.size();
    }

    private static int info(CommandContext<CommandSourceStack> ctx) {
        Region region = find(ctx);
        if (region == null) return 0;
        row(ctx, region);
        if (region.isWholeDimension()) {
            ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "whole", region.getDimension().toString()), false);
        }
        for (int i = 0; i < region.getAreas().size() && !region.isWholeDimension(); i++) {
            RegionArea area = region.getAreas().get(i);
            int number = i + 1;
            ctx.getSource().sendSuccess(() -> area.isWholeHeight()
                    ? PlayerText.of(KEY + "area_flat", number, area.x1(), area.z1(), area.x2(), area.z2(),
                            region.getDimension().toString())
                    : PlayerText.of(KEY + "area", number, area.x1() + " " + area.y1() + " " + area.z1(),
                            area.x2() + " " + area.y2() + " " + area.z2(), region.getDimension().toString()), false);
        }
        ObjectNode tree = tree(region);
        for (String field : FIELDS.keySet()) {
            if (!tree.has(field) || List.of("name", "dimension", "wholeDimension").contains(field)) continue;
            String value = field.equals("color") ? String.format("#%06X", region.getColor()) : tree.get(field).asText();
            ctx.getSource().sendSuccess(() -> Component.literal("  " + field + ": " + value), false);
        }
        region.getRules().forEach((rule, decision) -> ctx.getSource().sendSuccess(() -> Component.literal(
                "  " + rule.key() + ": " + decision.name().toLowerCase(java.util.Locale.ROOT)), false));
        if (!region.getEnterConditions().isEmpty()) {
            ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "conditions", region.getEnterConditions().size()), false);
        }
        return 1;
    }

    private static int teleport(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        Region region = find(ctx);
        if (region == null) return 0;
        return WorldEditor.goToRegion(player, mod(ctx), region.getId())
                ? done(ctx, "arrived", region.getName()) : fail(ctx, "no_place", region.getName());
    }

    // ---- making ----

    private static int wand(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ItemStack wand = new ItemStack(StoryNpcsItems.REGION_WAND.get());
        if (!player.getInventory().add(wand)) player.drop(wand, false);
        return done(ctx, "wand_given");
    }

    private static int height(CommandContext<CommandSourceStack> ctx, boolean whole) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ItemStack wand = RegionWandItem.held(player);
        var mark = RegionWandItem.mark(wand).filter(one -> one.second() != null).orElse(null);
        if (mark == null) return fail(ctx, "nothing_marked");
        var changed = new RegionWandItem.Mark(mark.dimension(), mark.first(), mark.second(), whole);
        RegionWandItem.setMark(wand, changed);
        RegionWandItem.offer(player, changed);
        return 1;
    }

    private static int openNew(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        WorldEditor.openNewRegion(ctx.getSource().getPlayerOrException(), mod(ctx));
        return 1;
    }

    private static int createRegion(CommandContext<CommandSourceStack> ctx) {
        String name = StringArgumentType.getString(ctx, "name").trim();
        if (name.isEmpty() || name.length() > Region.MAX_NAME) return fail(ctx, "bad_name", Region.MAX_NAME);
        Region region = new Region(EntryIds.forName(name, "region",
                taken -> mod(ctx).getRegistry().getRegion(taken).isPresent()), name);
        region.setDimension(NamespacedId.of(ctx.getSource().getLevel().dimension().location().toString()));
        region.setAreas(List.of(area(ctx)));
        return save(ctx, region) ? done(ctx, "created", name, region.getId().toString()) : 0;
    }

    private static int edit(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        if (find(ctx) == null) return 0;
        WorldEditor.openRegion(player, mod(ctx), id(ctx));
        return 1;
    }

    private static int delete(CommandContext<CommandSourceStack> ctx) {
        Region region = find(ctx);
        if (region == null) return 0;
        var service = mod(ctx).getApplicationService();
        var result = service.deleteRegion(
                StoryNpcsCommands.commandMutationRequest(ctx, service, "region", "delete", region.getId()));
        return result.applied() ? done(ctx, "deleted", region.getName()) : fail(ctx, "not_saved", result.formatReport(5));
    }

    // ---- changing ----

    private static int addMarked(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        var mark = RegionWandItem.mark(RegionWandItem.held(player)).filter(one -> one.second() != null).orElse(null);
        if (mark == null) return fail(ctx, "nothing_marked");
        Region region = find(ctx);
        if (region == null) return 0;
        if (!region.getDimension().toString().equals(mark.dimension())) {
            return fail(ctx, "other_dimension", region.getName(), region.getDimension().toString());
        }
        int added = addArea(ctx, mark.area().orElseThrow());
        if (added > 0) RegionWandItem.done(player);
        return added;
    }

    private static int addArea(CommandContext<CommandSourceStack> ctx, RegionArea area) {
        Region region = find(ctx);
        if (region == null) return 0;
        List<RegionArea> areas = new ArrayList<>(region.getAreas());
        areas.add(area);
        return change(ctx, region, tree -> tree.set("areas", JSON.valueToTree(areas)))
                ? done(ctx, "area_added", region.getName(), areas.size()) : 0;
    }

    private static int removeArea(CommandContext<CommandSourceStack> ctx) {
        Region region = find(ctx);
        if (region == null) return 0;
        int number = IntegerArgumentType.getInteger(ctx, "number");
        if (number > region.getAreas().size()) return fail(ctx, "no_such_area", region.getName(), region.getAreas().size());
        List<RegionArea> areas = new ArrayList<>(region.getAreas());
        areas.remove(number - 1);
        return change(ctx, region, tree -> tree.set("areas", JSON.valueToTree(areas)))
                ? done(ctx, "area_removed", region.getName(), areas.size()) : 0;
    }

    private static int set(CommandContext<CommandSourceStack> ctx, String written) {
        Region region = find(ctx);
        if (region == null) return 0;
        String field = StringArgumentType.getString(ctx, "field");
        FieldKind kind = FIELDS.get(field);
        if (kind == null) return fail(ctx, "no_such_field", field, String.join(", ", FIELDS.keySet()));
        String value = written.trim();
        boolean readable = switch (kind) {
            case TEXT -> true;
            case NUMBER -> value.matches("-?\\d{1,9}");
            case YES_NO -> value.equals("true") || value.equals("false");
            case COLOR -> value.matches("#?[0-9a-fA-F]{6}");
        };
        if (!readable) return fail(ctx, "bad_value." + kind.name().toLowerCase(java.util.Locale.ROOT), field);
        boolean changed = change(ctx, region, tree -> {
            switch (kind) {
                case TEXT -> tree.put(field, value);
                case NUMBER -> tree.put(field, Integer.parseInt(value));
                case YES_NO -> tree.put(field, Boolean.parseBoolean(value));
                case COLOR -> tree.put(field, Integer.parseInt(value.replace("#", ""), 16));
            }
        });
        return !changed ? 0 : value.isEmpty() ? done(ctx, "cleared", region.getName(), field)
                : done(ctx, "changed", region.getName(), field, value);
    }

    private static int rule(CommandContext<CommandSourceStack> ctx, RegionRule.Decision decision) {
        Region region = find(ctx);
        if (region == null) return 0;
        String name = StringArgumentType.getString(ctx, "rule");
        RegionRule rule = Arrays.stream(RegionRule.values()).filter(one -> one.key().equalsIgnoreCase(name))
                .findFirst().orElse(null);
        if (rule == null) return fail(ctx, "no_such_rule", name,
                String.join(", ", Arrays.stream(RegionRule.values()).map(RegionRule::key).toList()));
        Map<RegionRule, RegionRule.Decision> rules = new java.util.EnumMap<>(RegionRule.class);
        rules.putAll(region.getRules());
        if (decision == null) rules.remove(rule); else rules.put(rule, decision);
        return change(ctx, region, tree -> tree.set("rules", JSON.valueToTree(rules)))
                ? done(ctx, "rule_changed", region.getName(), rule.key(),
                        decision == null ? "default" : decision.name().toLowerCase(java.util.Locale.ROOT)) : 0;
    }

    // ---- players ----

    private static int forget(CommandContext<CommandSourceStack> ctx, NamespacedId region) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(ctx, "player");
        int forgotten = mod(ctx).getApplicationService().forgetRegions(player.getUUID(), region);
        return forgotten == 0 ? fail(ctx, "found_none", player.getScoreboardName())
                : done(ctx, "forgotten", forgotten, player.getScoreboardName()) * forgotten;
    }

    private static int bypass(CommandContext<CommandSourceStack> ctx, boolean free) throws CommandSyntaxException {
        mod(ctx).getRegions().setTreatedLikeOthers(ctx.getSource().getPlayerOrException(), !free);
        return done(ctx, free ? "bypass_on" : "bypass_off");
    }
}
