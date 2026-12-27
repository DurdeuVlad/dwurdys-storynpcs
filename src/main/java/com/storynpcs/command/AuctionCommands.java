package com.storynpcs.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.auction.AuctionListing;
import com.storynpcs.domain.auction.ItemFilter;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.role.auction.AuctioneerRole;
import com.storynpcs.item.Payment;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/** {@code /storynpcs auction}: what everybody sells. {@code /storynpcs npc auctioneer}: makes an NPC an auctioneer. */
final class AuctionCommands {

    private static final String KEY = "command.storynpcs.auction.";
    private static final int PAGE = 10;

    private static final SuggestionProvider<CommandSourceStack> MARKETS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(mod(ctx).getRegistry().getAllNpcs().stream().map(NpcDefinition::getAuctioneer)
                    .filter(java.util.Objects::nonNull).map(AuctioneerRole::getMarket).distinct(), builder);

    private AuctionCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> create() {
        return Commands.literal("auction").requires(Right.AUCTIONS::has)
                .then(Commands.literal("list").executes(ctx -> list(ctx, 1))
                        .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                .executes(ctx -> list(ctx, IntegerArgumentType.getInteger(ctx, "page")))))
                .then(Commands.literal("return").then(Commands.argument("id", UuidArgument.uuid())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(open(ctx).stream()
                                .map(listing -> listing.id().toString()), builder))
                        .executes(AuctionCommands::giveBack)))
                .then(Commands.literal("open").then(Commands.argument("players", EntityArgument.players())
                        .executes(ctx -> openFor(ctx, AuctioneerRole.MAIN_MARKET))
                        .then(Commands.argument("market", StringArgumentType.word()).suggests(MARKETS)
                                .executes(ctx -> openFor(ctx, StringArgumentType.getString(ctx, "market"))))));
    }

    private static StoryNpcs mod(CommandContext<CommandSourceStack> ctx) {
        return StoryNpcsAccess.require(ctx.getSource().getLevel());
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendFailure(PlayerText.of(KEY + key, args));
        return 0;
    }

    // ---- what is on sale ----

    private static List<AuctionListing> open(CommandContext<CommandSourceStack> ctx) {
        return mod(ctx).getAuctions().all().stream().filter(listing -> listing.state() == AuctionListing.State.OPEN)
                .sorted(Comparator.comparingLong(AuctionListing::listedAt).reversed()).toList();
    }

    private static int list(CommandContext<CommandSourceStack> ctx, int page) {
        List<AuctionListing> all = open(ctx);
        if (all.isEmpty()) return fail(ctx, "nothing");
        int pages = (all.size() + PAGE - 1) / PAGE;
        int at = Math.min(page, pages);
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "headline", all.size(), at, pages), false);
        var registries = ctx.getSource().registryAccess();
        for (AuctionListing listing : all.subList((at - 1) * PAGE, Math.min(all.size(), at * PAGE))) {
            String command = "/storynpcs auction return " + listing.id();
            Component giveBack = PlayerText.of(KEY + "return_button").withStyle(style -> style
                    .withColor(net.minecraft.ChatFormatting.AQUA)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command))));
            ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "line", listing.sellerName(),
                    mod(ctx).getAuctions().what(registries, listing), Payment.amount(registries, listing.priceItem(), listing.price()),
                    listing.market(), giveBack), false);
        }
        return all.size();
    }

    private static int giveBack(CommandContext<CommandSourceStack> ctx) {
        Optional<AuctionListing> back;
        try {
            back = mod(ctx).getAuctions().giveBack(ctx.getSource().getServer(), UuidArgument.getUuid(ctx, "id"));
        } catch (IOException notSaved) {
            StoryNpcs.LOGGER.error("An auction could not be taken off the market", notSaved);
            return fail(ctx, "not_saved");
        }
        if (back.isEmpty()) return fail(ctx, "not_on_sale");
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "returned",
                mod(ctx).getAuctions().what(ctx.getSource().registryAccess(), back.get()), back.get().sellerName()), true);
        return 1;
    }

    private static int openFor(CommandContext<CommandSourceStack> ctx, String market) throws CommandSyntaxException {
        if (!AuctioneerRole.isMarket(market)) return fail(ctx, "bad_market");
        // With the price and the fees of the NPC that has this market.
        AuctioneerRole role = mod(ctx).getRegistry().getAllNpcs().stream().map(NpcDefinition::getAuctioneer)
                .filter(one -> one != null && one.getMarket().equals(market)).findFirst().orElseGet(() -> {
                    AuctioneerRole fresh = new AuctioneerRole();
                    fresh.setMarket(market);
                    return fresh;
                });
        int opened = 0;
        Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "players");
        for (ServerPlayer player : players) {
            if (mod(ctx).getAuctions().open(player, PlayerText.of("gui.storynpcs.auction.title").getString(), role)) opened++;
        }
        return opened;
    }

    // ---- the NPC ----

    static LiteralArgumentBuilder<CommandSourceStack> npc(SuggestionProvider<CommandSourceStack> npcIds) {
        var npc = Commands.argument("npc_id", ResourceLocationArgument.id()).suggests(npcIds)
                .then(Commands.literal("on").executes(ctx -> change(ctx, role -> {}, "on")))
                .then(Commands.literal("off").executes(AuctionCommands::turnOff))
                .then(Commands.literal("market").then(Commands.argument("market", StringArgumentType.word()).suggests(MARKETS)
                        .executes(ctx -> {
                            String market = StringArgumentType.getString(ctx, "market");
                            return AuctioneerRole.isMarket(market) ? change(ctx, role -> role.setMarket(market), "changed") : fail(ctx, "bad_market");
                        })))
                .then(Commands.literal("price_item").then(Commands.argument("item", ResourceLocationArgument.id())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggestResource(BuiltInRegistries.ITEM.keySet(), builder))
                        .executes(ctx -> {
                            var item = ResourceLocationArgument.getId(ctx, "item");
                            if (!BuiltInRegistries.ITEM.containsKey(item)) return fail(ctx, "no_item", item.toString());
                            return change(ctx, role -> role.setPriceItem(ItemKind.of(item.toString())), "changed");
                        })))
                .then(Commands.literal("sale_fee").then(percent()
                        .executes(ctx -> change(ctx, role -> role.setSaleFeePercent(percent(ctx)), "changed"))))
                .then(Commands.literal("listing_fee").then(percent()
                        .executes(ctx -> change(ctx, role -> role.setListingFeePercent(percent(ctx)), "changed"))))
                .then(Commands.literal("accepts").then(Commands.argument("items", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            String text = StringArgumentType.getString(ctx, "items").trim();
                            var entries = text.equals("everything") ? Optional.of(List.<String>of()) : ItemFilter.parse(text);
                            if (entries.isEmpty() || entries.get().size() > AuctioneerRole.MAX_ACCEPTS) return fail(ctx, "bad_items", text);
                            return change(ctx, role -> role.setAccepts(entries.get()), "changed");
                        })));
        return Commands.literal("auctioneer").requires(Right.NPCS::has).then(npc);
    }

    /** -1 is the fee of the server. */
    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, Integer> percent() {
        return Commands.argument("percent", IntegerArgumentType.integer(AuctioneerRole.SERVER_FEE, 100));
    }

    private static int percent(CommandContext<CommandSourceStack> ctx) { return IntegerArgumentType.getInteger(ctx, "percent"); }

    private static NpcDefinition find(CommandContext<CommandSourceStack> ctx) {
        var id = NamespacedId.of(ResourceLocationArgument.getId(ctx, "npc_id").toString());
        NpcDefinition npc = mod(ctx).getRegistry().getNpc(id).orElse(null);
        if (npc == null) ctx.getSource().sendFailure(PlayerText.of(KEY + "no_npc", id.toString()));
        return npc;
    }

    private static int change(CommandContext<CommandSourceStack> ctx, Consumer<AuctioneerRole> change, String done) {
        return mutate(ctx, npc -> {
            if (npc.getAuctioneer() == null) npc.setAuctioneer(new AuctioneerRole());
            change.accept(npc.getAuctioneer());
        }, done);
    }

    private static int turnOff(CommandContext<CommandSourceStack> ctx) { return mutate(ctx, npc -> npc.setAuctioneer(null), "off"); }

    private static int mutate(CommandContext<CommandSourceStack> ctx, Consumer<NpcDefinition> change, String done) {
        NpcDefinition npc = find(ctx);
        if (npc == null) return 0;
        var result = StoryNpcsCommands.mutateNpc(ctx, mod(ctx).getApplicationService(), npc.getId(), change);
        if (result.hasErrors()) {
            ctx.getSource().sendFailure(Component.translatableEscape("command.storynpcs.validation_failed", result.formatReport(5)));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "npc." + done, npc.getId().toString()), true);
        return 1;
    }
}
