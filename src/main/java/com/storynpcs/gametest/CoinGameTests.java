package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.item.Coins;
import com.storynpcs.item.Payment;
import com.storynpcs.item.StoryNpcsItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The wallet: earning, paying, picking up, dying, and earning while away. */
public class CoinGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";

    @GameTest(template = TEMPLATE, batch = "coins")
    public static void aPriceIsTakenFromTheWalletFirst(GameTestHelper helper) {
        ServerPlayer player = RankingGameTests.player(helper, "CoinPayer");
        Coins.setWallet(player, 100);
        player.getInventory().setItem(0, new ItemStack(StoryNpcsItems.COIN.get(), 30));
        player.getInventory().setItem(1, Coins.pouch(500));
        equal(helper, Payment.held(player, ItemKind.COIN), 630, "everything counts");

        Payment.take(player, ItemKind.COIN, 110);
        equal(helper, Coins.inWallet(player), 0, "the wallet first");
        equal(helper, player.getInventory().getItem(0).getCount(), 20, "then loose coins");
        Payment.take(player, ItemKind.COIN, 220);
        equal(helper, Coins.in(player.getInventory().getItem(1)), 300, "and change from the pouch");
        helper.assertTrue(Payment.missing(player, ItemKind.COIN, 301).isPresent(), "one coin too few");
        Payment.take(player, ItemKind.COIN, 300);
        helper.assertTrue(player.getInventory().isEmpty(), "an empty pouch is gone");
        PartyGameTests.leave(player);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = "coin_saved")
    public static void theWalletIsSavedInTheFormThatNewerVersionsRead(GameTestHelper helper) {
        ServerPlayer player = RankingGameTests.player(helper, "CoinSaver");
        Coins.setWallet(player, 40);
        var output = net.minecraft.world.level.storage.TagValueOutput.createWithContext(
                net.minecraft.util.ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
        player.saveWithoutId(output);
        var saved = output.buildResult().getCompoundOrEmpty("neoforge:attachments");
        equal(helper, saved.getCompoundOrEmpty("storynpcs:wallet").getIntOr("coins", 0), 40, "saved as " + saved);
        PartyGameTests.leave(player);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = "coins")
    public static void whatDoesNotFitComesAsItems(GameTestHelper helper) {
        ServerPlayer player = RankingGameTests.player(helper, "CoinRich");
        long most = ServerSettings.COINS_MOST.get();
        try {
            ServerSettings.COINS_MOST.set(1_000L);
            Coins.setWallet(player, 990);
            Payment.give(player, ItemKind.COIN, 250);
            equal(helper, Coins.inWallet(player), 1_000, "a full wallet");
            equal(helper, Coins.held(player), 1_240, "nothing is lost");
            Coins.withdraw(player, 100);
            equal(helper, Coins.inWallet(player), 900, "taken out of the wallet");
            equal(helper, Coins.held(player), 1_240, "and now in the inventory");
        } finally {
            ServerSettings.COINS_MOST.set(most);
        }
        PartyGameTests.leave(player);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = "coins", timeoutTicks = 100)
    public static void coinsOnTheGroundGoIntoTheWallet(GameTestHelper helper) {
        ServerPlayer player = RankingGameTests.player(helper, "CoinFinder");
        ServerPlayer other = RankingGameTests.player(helper, "CoinOther");
        var spot = helper.absoluteVec(new BlockPos(1, 1, 1).getCenter());
        var pouch = new ItemEntity(helper.getLevel(), spot.x, spot.y, spot.z, Coins.pouch(700));
        pouch.setTarget(player.getUUID());
        pouch.setNoPickUpDelay();
        pouch.playerTouch(other);
        equal(helper, Coins.held(other), 0, "somebody else's loot");
        for (int i = 0; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
        pouch.playerTouch(player);
        equal(helper, Coins.inWallet(player), 700, "also with a full inventory");
        helper.assertTrue(pouch.isRemoved(), "the pouch is gone");
        PartyGameTests.leave(player, other);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = "coins")
    public static void withoutWalletsCoinsAreItems(GameTestHelper helper) {
        ServerPlayer player = RankingGameTests.player(helper, "CoinItems");
        Coins.setWallet(player, 50);
        ServerSettings.COINS_WALLET.set(false);
        try {
            equal(helper, Coins.held(player), 0, "the wallet does not count");
            Payment.give(player, ItemKind.COIN, 200);
            equal(helper, Coins.held(player), 200, "but items do");
            Payment.take(player, ItemKind.COIN, 150);
            equal(helper, Coins.held(player), 50, "and pay");
        } finally {
            ServerSettings.COINS_WALLET.set(true);
        }
        equal(helper, Coins.inWallet(player), 50, "the wallet is still there afterwards");
        PartyGameTests.leave(player);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = "coins")
    public static void whoIsAwayGetsTheirCoinsLater(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        ServerPlayer player = RankingGameTests.player(helper, "CoinAway");
        var id = player.getUUID();
        PartyGameTests.leave(player);
        try {
            mod.getWallets().pay(server, id, 40);
            mod.getWallets().pay(server, id, 2);
        } catch (java.io.IOException notSaved) {
            helper.fail("not saved: " + notSaved);
        }
        ServerPlayer back = RankingGameTests.player(helper, "CoinAway", id);
        equal(helper, Coins.inWallet(back), 42, "both payments");
        PartyGameTests.leave(back);
        ServerPlayer again = RankingGameTests.player(helper, "CoinAway", id);
        equal(helper, Coins.inWallet(again), 42, "saved with the player, and paid only once");
        PartyGameTests.leave(again);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = "coins")
    public static void theDeadDropTheirShare(GameTestHelper helper) {
        ServerPlayer player = RankingGameTests.player(helper, "CoinDead");
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var spot = helper.absoluteVec(new BlockPos(1, 1, 1).getCenter());
        player.teleportTo(spot.x, spot.y, spot.z);
        Coins.setWallet(player, 200);
        player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket()); // until then nothing harms them
        ServerSettings.COINS_DEATH_LOSS_PERCENT.set(25L);
        try {
            player.hurt(player.damageSources().genericKill(), Float.MAX_VALUE);
        } finally {
            ServerSettings.COINS_DEATH_LOSS_PERCENT.set(0L);
        }
        equal(helper, Coins.inWallet(player), 150, "a quarter is gone");
        var lying = helper.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(4)).stream()
                .mapToInt(item -> Coins.in(item.getItem())).sum();
        equal(helper, lying, 50, "and lies on the ground");
        ServerPlayer respawned = helper.getLevel().getServer().getPlayerList().respawn(player, false,
                net.minecraft.world.entity.Entity.RemovalReason.KILLED);
        equal(helper, Coins.inWallet(respawned), 150, "the rest is still there");
        PartyGameTests.leave(respawned);
        helper.succeed();
    }

    static void equal(GameTestHelper helper, int found, int wanted, String what) {
        helper.assertTrue(found == wanted, what + ": " + found + " instead of " + wanted);
    }
}
