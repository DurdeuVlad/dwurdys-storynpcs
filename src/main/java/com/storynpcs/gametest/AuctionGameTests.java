package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.auction.AuctionListing;
import com.storynpcs.domain.auction.AuctionListing.State;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.role.auction.AuctioneerRole;
import com.storynpcs.item.Coins;
import com.storynpcs.item.Payment;
import com.storynpcs.network.ServerboundAuctionPayload;
import com.storynpcs.network.ServerboundAuctionPayload.Action;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** Players who sell to each other at an auctioneer. Each test has a market of its own. */
@GameTestHolder(StoryNpcs.MOD_ID)
@PrefixGameTestTemplate(false)
public class AuctionGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";

    @GameTest(template = TEMPLATE, batch = "auctions")
    public static void aThingChangesHandsForItsPrice(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        ServerPlayer seller = trader(helper, "AuctionSeller", "test_sale", ItemKind.COIN);
        ServerPlayer buyer = trader(helper, "AuctionBuyer", "test_sale", ItemKind.COIN);
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.set(DataComponents.CUSTOM_NAME, Component.literal("Oathkeeper"));
        sword.setDamageValue(17);
        seller.getInventory().setItem(4, sword.copy());
        sell(mod, seller, 4, 1, 200);
        helper.assertTrue(seller.getInventory().getItem(4).isEmpty(), "it is with the auctioneer now");
        AuctionListing listing = only(helper, mod, seller);

        mod.getAuctions().act(seller, ServerboundAuctionPayload.of(Action.BUY, listing.id()));
        helper.assertTrue(only(helper, mod, seller).state() == State.OPEN, "nobody buys their own things");
        Coins.setWallet(buyer, 199);
        mod.getAuctions().act(buyer, ServerboundAuctionPayload.of(Action.BUY, listing.id()));
        CoinGameTests.equal(helper, Coins.inWallet(buyer), 199, "one coin too few");
        Coins.setWallet(buyer, 230);
        mod.getAuctions().act(buyer, ServerboundAuctionPayload.of(Action.BUY, listing.id()));
        CoinGameTests.equal(helper, Coins.inWallet(buyer), 30, "the price is paid");
        helper.assertTrue(ItemStack.matches(buyer.getInventory().getItem(0), sword), "with its name and its scratches");
        CoinGameTests.equal(helper, Coins.inWallet(seller), 190, "without the fee of 5 percent");
        helper.assertTrue(of(mod, seller).isEmpty(), "nothing is left to collect");
        mod.getAuctions().act(buyer, ServerboundAuctionPayload.of(Action.BUY, listing.id()));
        CoinGameTests.equal(helper, Coins.inWallet(buyer), 30, "a second click buys nothing");
        PartyGameTests.leave(seller, buyer);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = "auctions")
    public static void whoIsAwayIsPaidOnReturn(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        ServerPlayer seller = trader(helper, "AuctionAway", "test_away", ItemKind.COIN);
        ServerPlayer buyer = trader(helper, "AuctionHere", "test_away", ItemKind.COIN);
        seller.getInventory().setItem(0, new ItemStack(Items.BREAD, 10));
        sell(mod, seller, 0, 4, 40);
        CoinGameTests.equal(helper, seller.getInventory().getItem(0).getCount(), 6, "only a part of the stack");
        UUID id = seller.getUUID();
        AuctionListing listing = only(helper, mod, seller);
        PartyGameTests.leave(seller);
        Coins.setWallet(buyer, 40);
        mod.getAuctions().act(buyer, ServerboundAuctionPayload.of(Action.BUY, listing.id()));
        CoinGameTests.equal(helper, buyer.getInventory().countItem(Items.BREAD), 4, "bought");
        ServerPlayer back = RankingGameTests.player(helper, "AuctionAway", id);
        CoinGameTests.equal(helper, Coins.inWallet(back), 38, "paid");
        CoinGameTests.equal(helper, back.getInventory().countItem(Items.BREAD), 6, "and the bread is not there twice");
        helper.assertTrue(of(mod, back).isEmpty(), "done");
        PartyGameTests.leave(back, buyer);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = "auctions")
    public static void otherMoneyWaitsAtTheAuctioneer(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        ServerPlayer seller = trader(helper, "AuctionGems", "test_gems", ItemKind.EMERALD);
        ServerPlayer buyer = trader(helper, "AuctionGemsToo", "test_gems", ItemKind.EMERALD);
        seller.getInventory().setItem(0, new ItemStack(Items.CAKE));
        sell(mod, seller, 0, 1, 20);
        buyer.getInventory().setItem(0, new ItemStack(Items.EMERALD, 32));
        mod.getAuctions().act(buyer, ServerboundAuctionPayload.of(Action.BUY, only(helper, mod, seller).id()));
        CoinGameTests.equal(helper, Payment.held(buyer, ItemKind.EMERALD), 12, "paid in emeralds");
        helper.assertTrue(only(helper, mod, seller).state() == State.SOLD, "the price waits");
        mod.getAuctions().act(buyer, ServerboundAuctionPayload.of(Action.COLLECT, only(helper, mod, seller).id()));
        CoinGameTests.equal(helper, Payment.held(buyer, ItemKind.EMERALD), 12, "but not for somebody else");
        mod.getAuctions().act(seller, ServerboundAuctionPayload.of(Action.COLLECT_ALL, null));
        CoinGameTests.equal(helper, Payment.held(seller, ItemKind.EMERALD), 19, "collected");
        helper.assertTrue(of(mod, seller).isEmpty(), "only once");
        PartyGameTests.leave(seller, buyer);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = "auctions")
    public static void nothingIsLostWithoutRoom(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        ServerPlayer seller = trader(helper, "AuctionFull", "test_full", ItemKind.COIN);
        seller.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 5));
        sell(mod, seller, 0, 5, 10);
        for (int i = 0; i < 36; i++) seller.getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
        UUID id = only(helper, mod, seller).id();
        mod.getAuctions().act(seller, ServerboundAuctionPayload.of(Action.CANCEL, id));
        helper.assertTrue(only(helper, mod, seller).state() == State.OPEN, "it stays where it is");
        seller.getInventory().setItem(7, new ItemStack(Items.DIAMOND, 59));
        mod.getAuctions().act(seller, ServerboundAuctionPayload.of(Action.CANCEL, id));
        CoinGameTests.equal(helper, seller.getInventory().getItem(7).getCount(), 64, "back on the same stack");
        helper.assertTrue(of(mod, seller).isEmpty(), "off the market");
        PartyGameTests.leave(seller);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = "auctions")
    public static void theRulesOfTheServerCount(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        ServerPlayer seller = trader(helper, "AuctionRules", "test_rules", ItemKind.COIN);
        var box = new ItemStack(Items.SHULKER_BOX);
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.ELYTRA))));
        seller.getInventory().setItem(0, box);
        seller.getInventory().setItem(1, new ItemStack(Items.IRON_SWORD));
        seller.getInventory().setItem(2, Coins.pouch(100));
        seller.getInventory().setItem(3, new ItemStack(Items.APPLE, 64));
        try {
            ServerSettings.AUCTIONS_BLOCKED_ITEMS.set(List.of("minecraft:elytra", "#minecraft:swords"));
            ServerSettings.AUCTIONS_LISTINGS_PER_PLAYER.set(2L);
            ServerSettings.AUCTIONS_LISTING_FEE_PERCENT.set(10L);
            ServerSettings.AUCTIONS_MAX_PRICE.set(1_000L);
            for (int slot = 0; slot < 3; slot++) sell(mod, seller, slot, 1, 10);
            sell(mod, seller, 3, 1, 1_001);
            sell(mod, seller, 3, 65, 10);
            sell(mod, seller, 3, 1, 0);
            mod.getAuctions().act(seller, ServerboundAuctionPayload.sell("minecraft:diamond", 3, 1, 10, 24));
            mod.getAuctions().act(seller, ServerboundAuctionPayload.sell("minecraft:apple", 3, 1, 10, 73));
            helper.assertTrue(of(mod, seller).isEmpty(), "none of these: " + of(mod, seller));
            sell(mod, seller, 3, 1, 500);
            CoinGameTests.equal(helper, Coins.held(seller), 50, "the fee for offering it is paid from the pouch");
            sell(mod, seller, 3, 1, 10);
            sell(mod, seller, 3, 1, 10);
            CoinGameTests.equal(helper, of(mod, seller).size(), 2, "two places");
            CoinGameTests.equal(helper, seller.getInventory().getItem(3).getCount(), 62, "and nothing more is taken");
            ServerSettings.AUCTIONS_ENABLED.set(false);
            sell(mod, seller, 3, 1, 10);
            mod.getAuctions().act(seller, ServerboundAuctionPayload.of(Action.CANCEL, of(mod, seller).getFirst().id()));
            CoinGameTests.equal(helper, of(mod, seller).size(), 1, "turned off, players still get their things back");
        } finally {
            ServerSettings.AUCTIONS_ENABLED.set(true);
            ServerSettings.AUCTIONS_BLOCKED_ITEMS.set(List.of());
            ServerSettings.AUCTIONS_LISTINGS_PER_PLAYER.set(10L);
            ServerSettings.AUCTIONS_LISTING_FEE_PERCENT.set(0L);
            ServerSettings.AUCTIONS_MAX_PRICE.set((long) ItemKind.MOST_COINS);
        }
        // From far away nothing works any more.
        var here = seller.position();
        seller.teleportTo(here.x + 100, here.y, here.z);
        mod.getAuctions().act(seller, ServerboundAuctionPayload.of(Action.CANCEL, of(mod, seller).getFirst().id()));
        CoinGameTests.equal(helper, of(mod, seller).size(), 1, "too far away");
        seller.teleportTo(here.x, here.y, here.z);
        mod.getAuctions().act(seller, ServerboundAuctionPayload.of(Action.CANCEL, of(mod, seller).getFirst().id()));
        CoinGameTests.equal(helper, of(mod, seller).size(), 0, "near again");
        PartyGameTests.leave(seller);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = "auctions")
    public static void theStaffTakesSomethingOff(GameTestHelper helper) throws java.io.IOException {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        ServerPlayer seller = trader(helper, "AuctionStaff", "test_staff", ItemKind.COIN);
        seller.getInventory().setItem(0, new ItemStack(Items.TNT, 3));
        sell(mod, seller, 0, 3, 10);
        UUID id = only(helper, mod, seller).id();
        var server = helper.getLevel().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "storynpcs auction return " + id);
        helper.assertTrue(only(helper, mod, seller).state() == State.RETURNED, "taken off by the command");
        mod.getAuctions().act(seller, ServerboundAuctionPayload.of(Action.COLLECT, id));
        CoinGameTests.equal(helper, seller.getInventory().countItem(Items.TNT), 3, "its owner has it again");
        PartyGameTests.leave(seller);
        helper.succeed();
    }

    // ---- helpers ----

    private static ServerPlayer trader(GameTestHelper helper, String name, String market, ItemKind money) {
        ServerPlayer player = RankingGameTests.player(helper, name);
        AuctioneerRole role = new AuctioneerRole();
        role.setMarket(market);
        role.setPriceItem(money);
        helper.assertTrue(StoryNpcsAccess.mod(helper.getLevel()).getAuctions().open(player, "Auctioneer", role), "the window opens");
        return player;
    }

    private static void sell(StoryNpcs mod, ServerPlayer seller, int slot, int count, int price) {
        mod.getAuctions().act(seller, ServerboundAuctionPayload.sell(
                com.storynpcs.runtime.auction.AuctionGoods.id(seller.getInventory().getItem(slot)), slot, count, price, 24));
    }

    private static List<AuctionListing> of(StoryNpcs mod, ServerPlayer seller) {
        return mod.getAuctions().all().stream().filter(listing -> listing.seller().equals(seller.getUUID())).toList();
    }

    private static AuctionListing only(GameTestHelper helper, StoryNpcs mod, ServerPlayer seller) {
        var all = of(mod, seller);
        helper.assertTrue(all.size() == 1, "one auction, not " + all.size());
        return all.getFirst();
    }
}
