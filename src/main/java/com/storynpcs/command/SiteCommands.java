package com.storynpcs.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.site.Look;
import com.storynpcs.domain.site.Site;
import com.storynpcs.domain.site.SiteSerde;
import com.storynpcs.editor.world.EntryIds;
import com.storynpcs.item.RegionWandItem;
import com.storynpcs.network.WorldEditor;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.runtime.site.SiteWorkshop;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/** {@code /storynpcs site}: places that look different to different players. */
public final class SiteCommands {

    private static final String KEY = "command.storynpcs.site.";
    private static final List<String> FIELDS = List.of("name", "enabled", "fade", "followLeader");
    /** What a mark of the wand without a height reaches below and above its corners. */
    private static final int BELOW = 4;
    private static final int ABOVE = 24;

    private static final SuggestionProvider<CommandSourceStack> SITES = (ctx, builder) ->
            SharedSuggestionProvider.suggest(mod(ctx).getRegistry().getAllSites().stream().map(site -> site.getId().toString()), builder);

    private SiteCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> create() {
        return Commands.literal("site").requires(Right.SITES::has)
                .then(Commands.literal("list").executes(SiteCommands::list))
                .then(Commands.literal("here").executes(SiteCommands::here))
                .then(Commands.literal("info").then(site().executes(SiteCommands::info)))
                .then(Commands.literal("new").executes(SiteCommands::openNew))
                .then(Commands.literal("create")
                        .then(Commands.literal("marked").then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(SiteCommands::createMarked)))
                        .then(Commands.argument("from", BlockPosArgument.blockPos()).then(Commands.argument("to", BlockPosArgument.blockPos())
                                .then(Commands.argument("name", StringArgumentType.greedyString()).executes(SiteCommands::createSite)))))
                .then(Commands.literal("edit").then(site().executes(SiteCommands::edit)))
                .then(Commands.literal("tp").then(site().executes(SiteCommands::teleport)))
                .then(Commands.literal("delete").then(site().executes(SiteCommands::delete)))
                .then(Commands.literal("set").then(site().then(Commands.argument("field", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(FIELDS, builder))
                        .then(Commands.argument("value", StringArgumentType.greedyString()).executes(SiteCommands::set)))))
                .then(Commands.literal("look")
                        .then(Commands.literal("add").then(site().then(Commands.argument("look", StringArgumentType.word())
                                .executes(ctx -> addLook(ctx, ""))
                                .then(Commands.argument("name", StringArgumentType.greedyString())
                                        .executes(ctx -> addLook(ctx, StringArgumentType.getString(ctx, "name")))))))
                        .then(Commands.literal("remove").then(site().then(look(false).executes(SiteCommands::removeLook))))
                        .then(Commands.literal("take").then(site().then(look(false).executes(ctx -> take(ctx, null))
                                .then(Commands.argument("corner", BlockPosArgument.blockPos())
                                        .executes(ctx -> take(ctx, BlockPosArgument.getLoadedBlockPos(ctx, "corner"))))))))
                .then(Commands.literal("build").then(site().then(look(false).executes(ctx -> build(ctx, null))
                        .then(Commands.literal("from").then(Commands.argument("start", StringArgumentType.word())
                                .suggests((ctx, builder) -> looks(ctx, builder, "world"))
                                .executes(ctx -> build(ctx, StringArgumentType.getString(ctx, "start"))))))))
                .then(Commands.literal("save").executes(ctx -> save(ctx, false, false))
                        .then(Commands.literal("all").executes(ctx -> save(ctx, true, false))))
                .then(Commands.literal("close").executes(ctx -> save(ctx, false, true)))
                .then(Commands.literal("discard").executes(SiteCommands::discard))
                .then(Commands.literal("leave").executes(SiteCommands::leave))
                .then(Commands.literal("show").then(Commands.argument("players", EntityArgument.players()).then(site()
                        .then(look(true).executes(SiteCommands::show)))))
                .then(Commands.literal("see").then(site().then(look(true).executes(SiteCommands::see))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> site() {
        return Commands.argument("site_id", ResourceLocationArgument.id()).suggests(SITES);
    }

    /** @param withWords whether "world" and "auto" are possible too */
    private static RequiredArgumentBuilder<CommandSourceStack, String> look(boolean withWords) {
        return Commands.argument("look", StringArgumentType.word()).suggests((ctx, builder) ->
                withWords ? looks(ctx, builder, Look.WORLD, Look.AUTO) : looks(ctx, builder));
    }

    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> looks(
            CommandContext<CommandSourceStack> ctx, com.mojang.brigadier.suggestion.SuggestionsBuilder builder, String... more) {
        List<String> words = new ArrayList<>(List.of(more));
        mod(ctx).getRegistry().getSite(id(ctx)).ifPresent(site -> site.getLooks().forEach(look -> words.add(look.getKey())));
        return SharedSuggestionProvider.suggest(words, builder);
    }

    // ---- helpers ----

    private static StoryNpcs mod(CommandContext<CommandSourceStack> ctx) { return StoryNpcsAccess.require(ctx.getSource().getLevel()); }

    private static NamespacedId id(CommandContext<CommandSourceStack> ctx) {
        return NamespacedId.of(ResourceLocationArgument.getId(ctx, "site_id").toString());
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendFailure(PlayerText.of(KEY + key, args));
        return 0;
    }

    private static int done(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + key, args), true);
        return 1;
    }

    private static void line(CommandContext<CommandSourceStack> ctx, Component text) { ctx.getSource().sendSuccess(() -> text, false); }

    private static Site find(CommandContext<CommandSourceStack> ctx) {
        Site found = mod(ctx).getRegistry().getSite(id(ctx)).orElse(null);
        if (found == null) fail(ctx, "unknown", id(ctx).toString());
        return found;
    }

    /** The look that was named, or null after the reason was said. */
    private static Look findLook(CommandContext<CommandSourceStack> ctx, Site site, String key) {
        Look look = site.look(key).orElse(null);
        if (look == null) fail(ctx, "unknown_look", site.getName(), key, words(site));
        return look;
    }

    private static String words(Site site) { return String.join(", ", site.getLooks().stream().map(Look::getKey).toList()); }

    private static boolean save(CommandContext<CommandSourceStack> ctx, Site site) {
        var service = mod(ctx).getApplicationService();
        var result = service.saveSite(StoryNpcsCommands.commandMutationRequest(ctx, service, "site", "replace", site.getId()), site);
        if (!result.applied()) fail(ctx, "not_saved", result.formatReport(5));
        return result.applied();
    }

    /** Changes a copy, so that a refused change leaves the site as it was. */
    private static boolean change(CommandContext<CommandSourceStack> ctx, Site site, Consumer<Site> change) {
        Site copy = SiteSerde.copy(site);
        try {
            change.accept(copy);
        } catch (IllegalArgumentException e) {
            fail(ctx, "not_saved", String.valueOf(e.getMessage()));
            return false;
        }
        return save(ctx, copy);
    }

    private static MutableComponent link(Component text, String command, boolean onlyWritten) {
        return Component.empty().append(text).withStyle(style -> style.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(onlyWritten ? ClickEvent.Action.SUGGEST_COMMAND : ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command))));
    }

    private static MutableComponent button(String key, String command) {
        return link(Component.literal("[").append(PlayerText.of(KEY + "button." + key)).append("]"), command, false);
    }

    // ---- looking ----

    private static int list(CommandContext<CommandSourceStack> ctx) {
        List<Site> all = new ArrayList<>(mod(ctx).getRegistry().getAllSites());
        if (all.isEmpty()) return fail(ctx, "none");
        all.sort(Comparator.comparing(site -> site.getId().toString()));
        for (Site site : all) {
            line(ctx, PlayerText.of(KEY + (site.isEnabled() ? "row" : "row_off"), site.getName(),
                    link(Component.literal(site.getId().toString()), "/storynpcs site info " + site.getId(), false), site.getLooks().size()));
        }
        return all.size();
    }

    private static int here(CommandContext<CommandSourceStack> ctx) {
        BlockPos at = BlockPos.containing(ctx.getSource().getPosition());
        String dimension = ctx.getSource().getLevel().dimension().location().toString();
        ServerPlayer player = ctx.getSource().getPlayer();
        var found = mod(ctx).getRegistry().getAllSites().stream().filter(site -> dimension.equals(site.getDimension().toString())
                && site.getArea().contains(at.getX(), at.getY(), at.getZ())).toList();
        if (found.isEmpty()) return fail(ctx, "none_here");
        for (Site site : found) {
            String seen = player == null ? Look.WORLD : mod(ctx).getSites().lookOf(player.getUUID(), site.getId());
            line(ctx, PlayerText.of(KEY + "here", site.getName(),
                    link(Component.literal(site.getId().toString()), "/storynpcs site info " + site.getId(), false), site.shownName(seen)));
        }
        return found.size();
    }

    private static int info(CommandContext<CommandSourceStack> ctx) {
        Site site = find(ctx);
        if (site == null) return 0;
        ServerPlayer player = ctx.getSource().getPlayer();
        RegionArea area = site.getArea();
        line(ctx, PlayerText.of(KEY + "info", site.getName(), site.getId().toString(), site.getDimension().toString(),
                area.x1() + " " + area.y1() + " " + area.z1(), area.x2() + " " + area.y2() + " " + area.z2()));
        if (!site.isEnabled()) line(ctx, PlayerText.of(KEY + "is_off").withStyle(ChatFormatting.YELLOW));
        if (player != null) {
            line(ctx, PlayerText.of(KEY + "you_see", site.shownName(mod(ctx).getSites().lookOf(player.getUUID(), site.getId())))
                    .append(mod(ctx).getSites().tried(player, site.getId()).isEmpty() ? Component.empty()
                            : Component.literal(" ").append(button("auto", "/storynpcs site see " + site.getId() + " auto"))));
        }
        looks(ctx.getSource(), mod(ctx), site);
        return 1;
    }

    /** One line for each look, with what can be done with it. */
    private static void looks(CommandSourceStack source, StoryNpcs mod, Site site) {
        String id = site.getId().toString();
        for (Look look : site.getLooks()) {
            boolean built = mod.getSites().hasBlocks(source.getServer(), site.getId(), look.getKey());
            MutableComponent text = PlayerText.of(KEY + (built ? "look_row" : "look_row_empty"), look.getShownName(), look.getKey(),
                    look.getConditions().size()).append(" ").append(button("build", "/storynpcs site build " + id + " " + look.getKey()));
            if (built) text.append(" ").append(button("see", "/storynpcs site see " + id + " " + look.getKey()));
            else text.append(" ").append(button("take", "/storynpcs site look take " + id + " " + look.getKey()));
            source.sendSuccess(() -> text, false);
        }
        if (site.getLooks().isEmpty()) {
            source.sendSuccess(() -> PlayerText.of(KEY + "no_looks", link(Component.literal("/storynpcs site build " + id + " ..."),
                    "/storynpcs site build " + id + " ", true)), false);
        }
    }

    /** After a site was saved in the editor: what is still to be built. */
    public static void offer(ServerPlayer player, StoryNpcs mod, NamespacedId id) {
        Site site = mod.getRegistry().getSite(id).orElse(null);
        if (site == null || !site.getLooks().isEmpty() && site.getLooks().stream()
                .allMatch(look -> mod.getSites().hasBlocks(player.server, id, look.getKey()))) return;
        looks(player.createCommandSourceStack(), mod, site);
    }

    private static int teleport(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        Site site = find(ctx);
        if (site == null) return 0;
        return WorldEditor.goToSite(player, mod(ctx), site.getId()) ? done(ctx, "arrived", site.getName())
                : fail(ctx, "build.no_world", site.getDimension().toString());
    }

    // ---- making ----

    private static int openNew(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        WorldEditor.openSite(ctx.getSource().getPlayerOrException(), mod(ctx), null);
        return 1;
    }

    /** What is marked with the wand; without a height, a little below and above the two corners. */
    public static Optional<Site> marked(ServerPlayer player) {
        var mark = RegionWandItem.mark(RegionWandItem.held(player)).filter(one -> one.second() != null).orElse(null);
        if (mark == null) return Optional.empty();
        RegionArea area = mark.area().orElseThrow();
        if (mark.wholeHeight()) {
            area = new RegionArea(area.x1(), Math.min(mark.first().getY(), mark.second().getY()) - BELOW, area.z1(),
                    area.x2(), Math.max(mark.first().getY(), mark.second().getY()) + ABOVE, area.z2());
        }
        Site site = new Site();
        site.setDimension(NamespacedId.of(mark.dimension()));
        site.setArea(area);
        return Optional.of(site);
    }

    private static int createMarked(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        Site site = marked(player).orElse(null);
        if (site == null) return fail(ctx, "nothing_marked");
        int made = create(ctx, site);
        if (made > 0) RegionWandItem.done(player);
        return made;
    }

    private static int createSite(CommandContext<CommandSourceStack> ctx) {
        BlockPos from = BlockPosArgument.getBlockPos(ctx, "from"), to = BlockPosArgument.getBlockPos(ctx, "to");
        Site site = new Site();
        site.setDimension(NamespacedId.of(ctx.getSource().getLevel().dimension().location().toString()));
        site.setArea(new RegionArea(from.getX(), from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ()));
        return create(ctx, site);
    }

    private static int create(CommandContext<CommandSourceStack> ctx, Site site) {
        String name = StringArgumentType.getString(ctx, "name").trim();
        if (name.isEmpty() || name.length() > Site.MAX_NAME) return fail(ctx, "bad_name", Site.MAX_NAME);
        site.setName(name);
        site.setId(EntryIds.forName(name, "site", taken -> mod(ctx).getRegistry().getSite(taken).isPresent()));
        if (!save(ctx, site)) return 0;
        done(ctx, "created", name, site.getId().toString());
        looks(ctx.getSource(), mod(ctx), site);
        return 1;
    }

    private static int edit(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        if (find(ctx) == null) return 0;
        WorldEditor.openSite(player, mod(ctx), id(ctx));
        return 1;
    }

    private static int delete(CommandContext<CommandSourceStack> ctx) {
        Site site = find(ctx);
        if (site == null) return 0;
        var service = mod(ctx).getApplicationService();
        var result = service.deleteSite(StoryNpcsCommands.commandMutationRequest(ctx, service, "site", "delete", site.getId()));
        return result.applied() ? done(ctx, "deleted", site.getName()) : fail(ctx, "not_saved", result.formatReport(5));
    }

    private static int set(CommandContext<CommandSourceStack> ctx) {
        Site site = find(ctx);
        if (site == null) return 0;
        String field = StringArgumentType.getString(ctx, "field"), value = StringArgumentType.getString(ctx, "value").trim();
        if (!FIELDS.contains(field)) return fail(ctx, "no_such_field", field, String.join(", ", FIELDS));
        boolean on = value.equals("true");
        if (!field.equals("name") && !on && !value.equals("false")) return fail(ctx, "bad_value", field);
        boolean changed = change(ctx, site, copy -> {
            switch (field) {
                case "name" -> copy.setName(value);
                case "enabled" -> copy.setEnabled(on);
                case "fade" -> copy.setFade(on);
                default -> copy.setFollowLeader(on);
            }
        });
        return changed ? done(ctx, "changed", site.getName(), field, value) : 0;
    }

    // ---- looks ----

    private static int addLook(CommandContext<CommandSourceStack> ctx, String name) {
        Site site = find(ctx);
        if (site == null) return 0;
        String key = StringArgumentType.getString(ctx, "look");
        if (site.look(key).isPresent()) return fail(ctx, "look_exists", site.getName(), key);
        if (!add(ctx, site, key, name.trim())) return 0;
        done(ctx, "look_added", site.getName(), key);
        looks(ctx.getSource(), mod(ctx), mod(ctx).getRegistry().getSite(site.getId()).orElse(site));
        return 1;
    }

    private static boolean add(CommandContext<CommandSourceStack> ctx, Site site, String key, String name) {
        if (!Look.isKey(key)) return fail(ctx, "bad_look", key) > 0;
        return change(ctx, site, copy -> {
            Look look = new Look(key, "");
            look.setName(name);
            List<Look> looks = new ArrayList<>(copy.getLooks());
            looks.add(look);
            copy.setLooks(looks);
        });
    }

    private static int removeLook(CommandContext<CommandSourceStack> ctx) {
        Site site = find(ctx);
        String key = StringArgumentType.getString(ctx, "look");
        if (site == null || findLook(ctx, site, key) == null) return 0;
        boolean changed = change(ctx, site, copy -> copy.setLooks(copy.getLooks().stream().filter(look -> !look.getKey().equals(key)).toList()));
        return changed ? done(ctx, "look_removed", site.getName(), key) : 0;
    }

    /** The blocks as they stand in the world now, or in a box of the same size somewhere else. */
    private static int take(CommandContext<CommandSourceStack> ctx, BlockPos corner) {
        Site site = find(ctx);
        String key = StringArgumentType.getString(ctx, "look");
        if (site == null || findLook(ctx, site, key) == null) return 0;
        ServerLevel level = ctx.getSource().getLevel();
        if (corner == null) {
            ResourceLocation name = ResourceLocation.tryParse(site.getDimension().toString());
            level = name == null ? null : ctx.getSource().getServer().getLevel(ResourceKey.create(Registries.DIMENSION, name));
            if (level == null) return fail(ctx, "build.no_world", site.getDimension().toString());
            corner = new BlockPos(site.getArea().x1(), site.getArea().y1(), site.getArea().z1());
        }
        var problem = mod(ctx).getSites().workshop().take(site, key, level, corner, ctx.getSource().getPlayer());
        if (problem.isPresent()) {
            ctx.getSource().sendFailure(problem.get());
            return 0;
        }
        return done(ctx, "taking", site.getName(), key);
    }

    // ---- building ----

    private static int build(CommandContext<CommandSourceStack> ctx, String start) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        Site site = find(ctx);
        if (site == null) return 0;
        String key = StringArgumentType.getString(ctx, "look");
        if (start != null && !site.knows(start)) return fail(ctx, "unknown_look", site.getName(), start, words(site));
        // Whoever wants to build a look that does not exist yet wants a new one.
        if (site.look(key).isEmpty()) {
            if (!add(ctx, site, key, "")) return 0;
            done(ctx, "look_added", site.getName(), key);
            site = mod(ctx).getRegistry().getSite(site.getId()).orElse(site);
        }
        return answer(ctx, mod(ctx).getSites().workshop().visit(player, site, key, start));
    }

    private static int answer(CommandContext<CommandSourceStack> ctx, Optional<Component> problem) {
        problem.ifPresent(ctx.getSource()::sendFailure);
        return problem.isPresent() ? 0 : 1;
    }

    private static int save(CommandContext<CommandSourceStack> ctx, boolean all, boolean closes) throws CommandSyntaxException {
        return answer(ctx, mod(ctx).getSites().workshop().save(ctx.getSource().getPlayerOrException(), all, closes));
    }

    private static int discard(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return mod(ctx).getSites().workshop().discard(ctx.getSource().getPlayerOrException()) ? done(ctx, "discarded")
                : fail(ctx, "build.not_here");
    }

    private static int leave(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        SiteWorkshop workshop = mod(ctx).getSites().workshop();
        return workshop.leave(ctx.getSource().getPlayerOrException()) ? done(ctx, "left") : fail(ctx, "build.not_here");
    }

    // ---- players ----

    private static int show(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "players");
        Site site = find(ctx);
        String key = StringArgumentType.getString(ctx, "look");
        if (site == null || !Look.AUTO.equals(key) && !Look.WORLD.equals(key) && findLook(ctx, site, key) == null) return 0;
        for (ServerPlayer player : players) mod(ctx).getApplicationService().giveLook(player.getUUID(), site.getId(), key);
        return done(ctx, Look.AUTO.equals(key) ? "shown_auto" : "shown", site.getName(), site.shownName(key), players.size()) * players.size();
    }

    private static int see(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        Site site = find(ctx);
        String key = StringArgumentType.getString(ctx, "look");
        if (site == null || !Look.AUTO.equals(key) && !Look.WORLD.equals(key) && findLook(ctx, site, key) == null) return 0;
        if (site.look(key).isPresent() && !mod(ctx).getSites().hasBlocks(player.server, site.getId(), key)) {
            return fail(ctx, "not_built", site.getName(), key);
        }
        mod(ctx).getSites().tryOut(player, site.getId(), key);
        return done(ctx, Look.AUTO.equals(key) ? "seeing_auto" : "seeing", site.getName(), site.shownName(key));
    }
}
