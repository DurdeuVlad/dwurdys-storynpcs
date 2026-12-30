package com.storynpcs.gametest;

import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.worldevent.EventMoment;
import com.storynpcs.domain.worldevent.EventOccupation;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.worldevent.EventSquad;
import com.storynpcs.domain.worldevent.EventStage;
import com.storynpcs.domain.worldevent.EventState;
import com.storynpcs.domain.worldevent.WorldEvent;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.runtime.OpenGround;
import com.storynpcs.runtime.worldevent.EventNews;
import com.storynpcs.runtime.worldevent.WorldEvents;
import com.storynpcs.StoryNpcsAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/** World events with real players and enemies. Each is a batch of its own, because they share the limits of the server. */
public class EventGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";
    private static final BlockPos MIDDLE = new BlockPos(7, 1, 7);

    @GameTest(template = TEMPLATE, timeoutTicks = 300, batch = "event_won")
    public static void everybodyWhoHelpedIsPaid(GameTestHelper helper) {
        WorldEvent event = event(helper, "won", defeat(1), defeat(1));
        event.setRewards(List.of(new QuestReward(QuestReward.Type.EXPERIENCE, "", 30)));
        event.setBestRewards(List.of(new QuestReward(QuestReward.Type.ITEM, "minecraft:emerald", 3)));
        event.setBestPlayers(1);
        ServerPlayer strong = player(helper, "Strong", 0), weak = player(helper, "Weak", 2), idle = player(helper, "Idle", 4);
        // Three players make one enemy two.
        start(helper, event);
        helper.succeedWhen(() -> {
            for (Mob enemy : events(helper).enemies(helper.getLevel().getServer(), event.getId())) {
                hit(enemy, weak, 1);
                hit(enemy, strong, 1000);
            }
            helper.assertTrue(events(helper).is(event.getId().toString(), "WON"), "both stages are won");
            helper.assertTrue(weak.totalExperience >= 30 && strong.totalExperience >= 30, "everybody who helped is paid");
            helper.assertTrue(idle.totalExperience == 0, "who only watched is not");
            helper.assertTrue(strong.getInventory().countItem(Items.EMERALD) == 3, "the best gets more");
            helper.assertTrue(weak.getInventory().countItem(Items.EMERALD) == 0, "and only the best");
            helper.assertTrue(events(helper).enemies(helper.getLevel().getServer(), event.getId()).isEmpty(), "nobody is left");
            end(helper, event, strong, weak, idle);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300, batch = "event_occupied")
    public static void aLostVillageIsHeldUntilItIsFreed(GameTestHelper helper) {
        WorldEvent event = event(helper, "occupied", defeat(2));
        EventOccupation occupation = new EventOccupation();
        occupation.setEnemies(List.of(squad(3)));
        occupation.setRewards(List.of(new QuestReward(QuestReward.Type.EXPERIENCE, "", 20)));
        event.setOccupation(occupation);
        event.setProtect(List.of(NamespacedId.of("storynpcs:test/event_elder")));
        StoryNpcEntity elder = npc(helper, "elder", new BlockPos(9, 1, 9));
        ServerPlayer hero = player(helper, "Hero", 0);
        start(helper, event);
        String id = event.getId().toString();
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(events(helper).enemies(helper.getLevel().getServer(), event.getId()).size() == 2, "two raiders came");
            helper.assertTrue(events(helper).closing(elder).isEmpty(), "the elder still talks");
            elder.hurt(elder.damageSources().genericKill(), 100_000);
            helper.assertTrue(events(helper).is(id, "OCCUPIED") && events(helper).is(id, "LOST"), "the raid is lost with the elder");
            StoryNpcEntity merchant = npc(helper, "merchant", new BlockPos(10, 1, 4));
            helper.assertTrue(events(helper).closing(merchant).isPresent(), "nobody trades in an occupied village");
            helper.assertTrue(StoryNpcsAccess.mod(elder).getApplicationService().meetsConditions(hero.getUUID(),
                    List.of(new DialogueCondition(DialogueCondition.Type.WORLD_EVENT, id, "==", "OCCUPIED"))), "conditions know it");
            helper.assertTrue(events(helper).start(helper.getLevel().getServer(), event.getId()).outcome()
                    == WorldEvents.Outcome.OCCUPIED, "and it cannot begin again");
            helper.assertTrue(EventNews.of(StoryNpcsAccess.mod(elder), helper.getLevel().getServer()).stream()
                    .anyMatch(news -> news.event() == event && news.rewards().equals(occupation.getRewards())),
                    "the journal says what there is to win by freeing it");
        });
        helper.runAfterDelay(80, () -> {
            helper.assertTrue(events(helper).enemies(helper.getLevel().getServer(), event.getId()).size() == 3, "one more joined the two");
            helper.succeedWhen(() -> {
                events(helper).enemies(helper.getLevel().getServer(), event.getId()).forEach(enemy -> hit(enemy, hero, 1000));
                helper.assertTrue(!events(helper).is(id, "OCCUPIED"), "the village is free");
                helper.assertTrue(hero.totalExperience >= 20, "and thankful");
                end(helper, event, hero);
            });
        });
    }

    /** What a server stop in the middle of a raid does, without stopping the server. */
    @GameTest(template = TEMPLATE, timeoutTicks = 300, batch = "event_restart")
    public static void aRaidGoesOnAfterARestart(GameTestHelper helper) {
        WorldEvent event = event(helper, "restart", defeat(4));
        ServerPlayer hero = player(helper, "Hero", 0);
        start(helper, event);
        var server = helper.getLevel().getServer();
        helper.runAfterDelay(40, () -> {
            var enemies = events(helper).enemies(server, event.getId());
            helper.assertTrue(enemies.size() == 4, "four came, " + enemies.size());
            helper.assertTrue(enemies.getFirst().teleport(new TeleportTransition(server.getLevel(Level.NETHER),
                    new Vec3(8, 90, 8), Vec3.ZERO, 0, 0, TeleportTransition.DO_NOTHING)) == null, "none leaves through a portal");
            hit(enemies.getFirst(), hero, 1000);
            events(helper).close();
            enemies.forEach(Mob::discard);
            events(helper).open(server.getWorldPath(LevelResource.ROOT).resolve("storynpcs").resolve("world_events"));
            helper.assertTrue(events(helper).is(event.getId().toString(), "RUNNING"), "it still runs");
        });
        helper.runAfterDelay(80, () -> {
            helper.assertTrue(events(helper).enemies(server, event.getId()).size() == 3, "the three who were left are back");
            helper.assertTrue(husks(helper) == 3, "and nobody twice, " + husks(helper));
            helper.assertTrue(events(helper).state(event.getId()).orElseThrow().helped.containsKey(hero.getUUID()), "the hero is known");
            end(helper, event, hero);
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "event_gather")
    public static void whatIsThrownIntoTheCircleCounts(GameTestHelper helper) {
        EventStage stage = new EventStage();
        stage.setGoal(EventStage.Goal.GATHER);
        stage.setItem(new ItemKind(NamespacedId.of("minecraft:wheat"), ""));
        stage.setAmount(10);
        stage.setPauseSeconds(0);
        stage.setRadius(3);
        WorldEvent event = event(helper, "gather", stage);
        ServerPlayer farmer = player(helper, "Farmer", 0);
        start(helper, event);
        Vec3 middle = Vec3.atBottomCenterOf(WorkGameTests.at(helper, MIDDLE));
        ItemEntity stone = new ItemEntity(helper.getLevel(), middle.x, middle.y, middle.z, new ItemStack(Items.STONE, 5));
        ItemEntity wheat = new ItemEntity(helper.getLevel(), middle.x, middle.y, middle.z, new ItemStack(Items.WHEAT, 14));
        wheat.setThrower(farmer);
        wheat.setPickUpDelay(400);
        stone.setPickUpDelay(400);
        helper.runAfterDelay(20, () -> {
            helper.getLevel().addFreshEntity(stone);
            helper.getLevel().addFreshEntity(wheat);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(events(helper).is(event.getId().toString(), "WON"), "ten are enough");
            helper.assertTrue(wheat.isAlive() && wheat.getItem().getCount() == 4, "the other four stay");
            helper.assertTrue(stone.isAlive() && stone.getItem().getCount() == 5, "and the stones");
            wheat.discard();
            stone.discard();
            end(helper, event, farmer);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 700, batch = "event_escort")
    public static void theCaravanWalksItsRoute(GameTestHelper helper) {
        NpcDefinition trader = definition(helper, "trader");
        EventStage stage = new EventStage();
        stage.setGoal(EventStage.Goal.ESCORT);
        stage.setPauseSeconds(0);
        stage.setCaravan(List.of(trader.getId(), NamespacedId.of("minecraft:cow")));
        stage.setRoute(List.of(point(helper, 3, 3), point(helper, 12, 3), point(helper, 12, 12)));
        stage.setSpeedPercent(150);
        WorldEvent event = event(helper, "escort", stage);
        ServerPlayer guard = player(helper, "Guard", 0);
        start(helper, event);
        helper.succeedWhen(() -> {
            helper.assertTrue(events(helper).is(event.getId().toString(), "WON"), "they arrive, at "
                    + events(helper).state(event.getId()).orElseThrow().caravan);
            helper.assertTrue(helper.getLevel().getEntities(StoryNpcRegistry.STORY_NPC.get(), WorkGameTests.area(helper),
                    npc -> npc.isAlive()).isEmpty(), "and go their way");
            end(helper, event, guard);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500, batch = "event_hold")
    public static void anEnemyOnThePlaceStopsTheClock(GameTestHelper helper) {
        EventStage stage = new EventStage();
        stage.setGoal(EventStage.Goal.HOLD);
        stage.setAmount(3);
        stage.setPauseSeconds(0);
        stage.setRadius(4);
        EventSquad one = squad(1);
        stage.setEnemies(List.of(one));
        WorldEvent event = event(helper, "hold", stage);
        EventMoment won = new EventMoment();
        won.setCommands(List.of("setblock %x% %y% %z% minecraft:gold_block"));
        event.setWon(won);
        ServerPlayer hero = player(helper, "Hero", 0);
        start(helper, event);
        var server = helper.getLevel().getServer();
        // It looks for a free spot at random, so it can come late. Until then nobody stands on the place.
        helper.startSequence().thenWaitUntil(() ->
                helper.assertTrue(!events(helper).enemies(server, event.getId()).isEmpty(), "the husk comes")
        ).thenExecute(() -> {
            hero.snapTo(Vec3.atBottomCenterOf(WorkGameTests.at(helper, MIDDLE)));
            events(helper).enemies(server, event.getId()).forEach(enemy ->
                    helper.assertTrue(enemy.teleport(new TeleportTransition(helper.getLevel(),
                            hero.position().add(1.5, 0, 0), Vec3.ZERO, 0, 0, TeleportTransition.DO_NOTHING)) != null,
                            "a command can move it"));
        }).thenExecuteAfter(70, () -> {
            EventState state = events(helper).state(event.getId()).orElseThrow();
            helper.assertTrue(state.isRunning() && state.progress == 0, "the husk is in the way, " + state.progress);
            events(helper).enemies(server, event.getId()).forEach(enemy -> hit(enemy, hero, 1000));
        }).thenExecuteAfter(90, () -> {
            helper.assertTrue(events(helper).is(event.getId().toString(), "WON"), "three seconds alone are enough");
            helper.assertTrue(helper.getLevel().getBlockState(WorkGameTests.at(helper, MIDDLE))
                    .is(net.minecraft.world.level.block.Blocks.GOLD_BLOCK), "and the world shows it");
            WorkGameTests.set(helper, MIDDLE, net.minecraft.world.level.block.Blocks.AIR);
            end(helper, event, hero);
        }).thenSucceed();
    }

    @GameTest(template = TEMPLATE, batch = "event_nether")
    public static void theGroundOfTheNetherIsNotItsRoof(GameTestHelper helper) {
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        nether.getChunk(0, 0);
        for (BlockPos pos : BlockPos.betweenClosed(2, 32, 2, 4, 127, 4)) {
            nether.setBlockAndUpdate(pos, (pos.getY() < 40 || pos.getY() > 60 && pos.getY() < 64 || pos.getY() > 100
                    ? Blocks.STONE : Blocks.AIR).defaultBlockState());
        }
        helper.assertTrue(OpenGround.at(nether, 3, 3).getY() == 40, "the lowest floor: " + OpenGround.at(nether, 3, 3));
        helper.succeed();
    }

    // ---- helpers ----

    private static WorldEvents events(GameTestHelper helper) { return StoryNpcsAccess.require(helper.getLevel()).getWorldEvents(); }

    private static EventPoint point(GameTestHelper helper, int x, int z) {
        Vec3 at = Vec3.atBottomCenterOf(WorkGameTests.at(helper, new BlockPos(x, 1, z)));
        return new EventPoint(at.x, at.y, at.z);
    }

    private static EventSquad squad(int count) {
        EventSquad squad = new EventSquad();
        squad.setId(NamespacedId.of("minecraft:husk"));
        squad.setCount(count);
        return squad;
    }

    private static EventStage defeat(int husks) {
        EventStage stage = new EventStage();
        stage.setPauseSeconds(0);
        stage.setEnemies(List.of(squad(husks)));
        return stage;
    }

    /** Its enemies come right at the middle, since the ground of a test is small. */
    private static WorldEvent event(GameTestHelper helper, String name, EventStage... stages) {
        WorkGameTests.ground(helper);
        helper.getLevel().getEntitiesOfClass(Husk.class, WorkGameTests.area(helper)).forEach(Husk::discard);
        WorldEvent event = new WorldEvent(NamespacedId.of("storynpcs:test/event_" + name), name);
        event.getPlace().setAt(point(helper, MIDDLE.getX(), MIDDLE.getZ()));
        event.getPlace().setRadius(12);
        event.getPlace().setEnemyDistance(2);
        event.setAnnounceTo(WorldEvent.Audience.NEARBY);
        event.setStages(List.of(stages));
        return event;
    }

    private static void start(GameTestHelper helper, WorldEvent event) {
        StoryNpcsAccess.require(helper.getLevel()).getRegistry().registerEvent(event);
        helper.assertTrue(event.validate().isValid(), event.validate().formatReport());
        var server = helper.getLevel().getServer();
        events(helper).end(server, event.getId(), EventState.Result.NONE);
        var attempt = events(helper).start(server, event.getId());
        helper.assertTrue(attempt.isStarted(), "it begins: " + attempt);
    }

    private static void end(GameTestHelper helper, WorldEvent event, ServerPlayer... players) {
        events(helper).end(helper.getLevel().getServer(), event.getId(), EventState.Result.NONE);
        StoryNpcsAccess.require(helper.getLevel()).getRegistry().removeEvent(event.getId());
        for (ServerPlayer player : players) WorkGameTests.leave(player);
    }

    private static int husks(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(Husk.class, WorkGameTests.area(helper), Husk::isAlive).size();
    }

    private static NpcDefinition definition(GameTestHelper helper, String name) {
        NpcDefinition definition = new NpcDefinition(NamespacedId.of("storynpcs:test/event_" + name), name);
        var service = StoryNpcsAccess.require(helper.getLevel()).getApplicationService();
        service.deleteNpc(definition.getId());
        service.createNpc(definition);
        return definition;
    }

    private static StoryNpcEntity npc(GameTestHelper helper, String name, BlockPos pos) {
        NpcDefinition definition = definition(helper, name);
        StoryNpcEntity npc = StoryNpcRegistry.STORY_NPC.get().create(helper.getLevel(), EntitySpawnReason.LOAD);
        npc.setDefinitionId(definition.getId().toString());
        npc.snapTo(Vec3.atBottomCenterOf(WorkGameTests.at(helper, pos)));
        helper.getLevel().addFreshEntity(npc);
        npc.setNoAi(true);
        return npc;
    }

    static ServerPlayer player(GameTestHelper helper, String name, int aside) {
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(
                new com.mojang.authlib.GameProfile(UUID.randomUUID(), name), false);
        var server = helper.getLevel().getServer();
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setInvulnerable(true);
        player.snapTo(Vec3.atBottomCenterOf(WorkGameTests.at(helper, new BlockPos(2 + aside, 1, 13))));
        return player;
    }

    private static void hit(Mob enemy, ServerPlayer player, float amount) {
        enemy.invulnerableTime = 0;
        enemy.hurt(player.damageSources().playerAttack(player), amount);
    }
}
