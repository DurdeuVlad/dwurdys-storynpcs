package com.storynpcs.gametest;

import com.mojang.authlib.GameProfile;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.MissingDrops;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcInventory;
import com.storynpcs.domain.npc.NpcInventory.LootFor;
import com.storynpcs.domain.npc.NpcInventory.LootMode;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.domain.panel.PlayerPanels.BossRow;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** How often players beat a boss, and which of its drops they have. */
@GameTestHolder(StoryNpcs.MOD_ID)
@PrefixGameTestTemplate(false)
public class BossLogGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "boss_log")
    public static void aDropCountsForWhoPicksItUpFirst(GameTestHelper helper) {
        StoryNpcEntity boss = boss(helper, "ground", LootFor.ANYONE, LootMode.NORMAL);
        StoryNpcs mod = StoryNpcsAccess.mod(boss);
        ServerPlayer hero = player(helper, "Hero");
        ServerPlayer trader = player(helper, "Trader");
        kill(boss, hero);
        BossRow before = row(mod, hero, boss);
        helper.assertTrue(before.defeats() == 1 && row(mod, trader, boss) == null, "beaten by one of them");
        helper.assertTrue(before.drops().size() == 2 && before.drops().getFirst().found() == 0, "nothing picked up yet");

        ItemEntity nugget = items(boss).getFirst();
        nugget.setPickUpDelay(0);
        nugget.playerTouch(hero);
        helper.assertTrue(row(mod, hero, boss).drops().getFirst().found() == 2, "both nuggets count");

        ItemEntity thrown = hero.drop(hero.getInventory().removeItem(hero.getInventory()
                .findSlotMatchingItem(Items.GOLD_NUGGET.getDefaultInstance()), 1), false);
        thrown.setPickUpDelay(0);
        thrown.playerTouch(trader);
        helper.assertTrue(trader.getInventory().countItem(Items.GOLD_NUGGET) == 1 && row(mod, trader, boss) == null,
                "a present does not count");
        finish(helper, boss, hero, trader);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "boss_log")
    public static void whatGoesStraightIntoTheInventoryCountsToo(GameTestHelper helper) {
        for (LootFor who : List.of(LootFor.ANYONE, LootFor.LAST_HIT)) {
            StoryNpcEntity boss = boss(helper, "auto", who, LootMode.AUTO_PICKUP);
            StoryNpcs mod = StoryNpcsAccess.mod(boss);
            ServerPlayer hero = player(helper, "Hero");
            kill(boss, hero);
            helper.assertTrue(row(mod, hero, boss).drops().getFirst().found() == 2, who + ": " + row(mod, hero, boss));
            end(boss, hero);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "boss_log")
    public static void theServerDecidesWhatTheLogTells(GameTestHelper helper) {
        StoryNpcEntity boss = boss(helper, "secrets", LootFor.ANYONE, LootMode.AUTO_PICKUP);
        StoryNpcs mod = StoryNpcsAccess.mod(boss);
        ServerPlayer hero = player(helper, "Hero");
        kill(boss, hero);
        try {
            helper.assertTrue(row(mod, hero, boss).drops().get(1).item().equals("minecraft:diamond"), "it is named");
            helper.assertTrue(row(mod, hero, boss).drops().get(1).chancePercent() == 0, "without its chance");
            ServerSettings.BOSSES_DROP_LOG_CHANCES.set(true);
            helper.assertTrue(row(mod, hero, boss).drops().getFirst().chancePercent() == 100, "with its chance");
            ServerSettings.BOSSES_DROP_LOG_MISSING.set(MissingDrops.UNKNOWN);
            helper.assertTrue(row(mod, hero, boss).drops().get(1).item().isEmpty(), "a surprise stays one");
            helper.assertTrue(row(mod, hero, boss).drops().getFirst().item().equals("minecraft:gold_nugget"), "what is found is known");
            ServerSettings.BOSSES_DROP_LOG.set(false);
            helper.assertTrue(row(mod, hero, boss) == null, "no log");
        } finally {
            ServerSettings.BOSSES_DROP_LOG.set(true);
            ServerSettings.BOSSES_DROP_LOG_CHANCES.set(false);
            ServerSettings.BOSSES_DROP_LOG_MISSING.set(MissingDrops.ITEM);
        }
        finish(helper, boss, hero);
    }

    // ---- fixtures ----

    private static StoryNpcEntity boss(GameTestHelper helper, String name, LootFor lootFor, LootMode mode) {
        NamespacedId id = NamespacedId.of("storynpcs:test/log_" + name);
        NpcDefinition definition = new NpcDefinition(id, name);
        definition.getDisplay().setBossBarMode(1);
        var inventory = new NpcInventory();
        inventory.setDrops(List.of(
                new NpcInventory.DropEntry(NpcItemStack.of(NamespacedId.of("minecraft:gold_nugget"), 2, ""), 100),
                new NpcInventory.DropEntry(NpcItemStack.of(NamespacedId.of("minecraft:diamond"), 1, ""), 100)));
        inventory.getDrops().get(1).setMinLevel(50);
        inventory.setLootFor(lootFor);
        inventory.setLootMode(mode);
        definition.setInventory(inventory);
        definition.setLevel(new com.storynpcs.domain.level.NpcLevel());
        StoryNpcEntity npc = helper.spawn(StoryNpcRegistry.STORY_NPC.get(), new BlockPos(1, 1, 1));
        var service = StoryNpcsAccess.mod(npc).getApplicationService();
        service.deleteNpc(id);
        service.createNpc(definition);
        npc.setDefinitionId(id.toString());
        return npc;
    }

    private static void kill(StoryNpcEntity boss, ServerPlayer hero) {
        boss.hurt(hero.damageSources().playerAttack(hero), Float.MAX_VALUE);
    }

    private static List<ItemEntity> items(StoryNpcEntity npc) {
        return npc.level().getEntitiesOfClass(ItemEntity.class, npc.getBoundingBox().inflate(3));
    }

    /** As in the journal of a player when the boss is nowhere, or null. */
    private static BossRow row(StoryNpcs mod, ServerPlayer player, StoryNpcEntity boss) {
        return mod.getBossLog().gone(player, Set.of()).stream()
                .filter(row -> row.npcId().equals(boss.getDefinitionId())).findFirst().orElse(null);
    }

    private static void end(StoryNpcEntity boss, ServerPlayer... players) {
        items(boss).forEach(ItemEntity::discard);
        for (ServerPlayer player : players) player.getServer().getPlayerList().remove(player);
        StoryNpcsAccess.mod(boss).getApplicationService().deleteNpc(NamespacedId.of(boss.getDefinitionId()));
        boss.discard();
    }

    private static void finish(GameTestHelper helper, StoryNpcEntity boss, ServerPlayer... players) {
        end(boss, players);
        helper.succeed();
    }

    private static ServerPlayer player(GameTestHelper helper, String name) {
        var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name), false);
        var server = helper.getLevel().getServer();
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.moveTo(helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        return player;
    }
}
