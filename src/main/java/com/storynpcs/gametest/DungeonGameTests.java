package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.boss.BossFight;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dungeon.Dungeon;
import com.storynpcs.domain.dungeon.DungeonDifficulty;
import com.storynpcs.domain.dungeon.DungeonPerson;
import com.storynpcs.domain.dungeon.DungeonRoom;
import com.storynpcs.domain.dungeon.DungeonSpot;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.worldevent.EventSquad;
import com.storynpcs.domain.worldevent.EventState;
import com.storynpcs.dungeon.Building;
import com.storynpcs.dungeon.DungeonLand;
import com.storynpcs.dungeon.Dungeons;
import com.storynpcs.dungeon.Workshop;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.network.ServerboundDungeonPayload.Action;
import com.storynpcs.permission.Right;
import com.storynpcs.service.MutationRequest;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.util.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.Level;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;

import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;

/** Whole dungeons with players in them. Each is a batch of its own, because the land for copies is shared. Copies are
 * built in real time while the ticks of a test run as fast as they can, so there are many of them. */
public class DungeonGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";

    /** Two friends go in, one is beaten, both open the chest, and they go home. */
    @GameTest(template = TEMPLATE, timeoutTicks = 9000, batch = "dungeon_party")
    public static void aPartyPlaysItsOwnCopy(GameTestHelper helper) {
        Dungeon dungeon = new Dungeon(id("crypt"), "Crypt");
        Building building = Workshop.startSmall(dungeon);
        DungeonRoom gate = new DungeonRoom(), boss = new DungeonRoom();
        gate.setGoal(DungeonRoom.Goal.USE);
        gate.setBlock(new EventPoint(249, 65, 252));
        gate.setItem(new ItemKind(NamespacedId.of("minecraft:tripwire_hook"), null));
        gate.setOpens(List.of(new RegionArea(256, 64, 260, 256, 64, 260)));
        gate.setCheckpoint(new DungeonSpot(252.5, 65, 255.5, 0));
        EventSquad keeper = new EventSquad(NamespacedId.of("minecraft:husk"), 1);
        keeper.setFixed(true);
        boss.setEnemies(List.of(keeper));
        dungeon.getRooms().getFirst().setEnemies(List.of(new EventSquad(NamespacedId.of("minecraft:zombie"), 2)));
        dungeon.setRooms(List.of(dungeon.getRooms().getFirst(), gate, boss));
        dungeon.setRewards(List.of(new QuestReward(QuestReward.Type.ITEM, "minecraft:emerald", 3)));
        dungeon.setChests(1);
        dungeon.setPrice(2);
        save(helper, dungeon, building);
        ServerPlayer anna = player(helper, "Anna"), ben = player(helper, "Ben");
        for (ServerPlayer one : List.of(anna, ben)) one.getInventory().add(new ItemStack(Items.EMERALD, 2));
        StoryNpcs mod = mod(helper);
        helper.assertTrue(mod.getPartyActions().invite(anna, ben) && mod.getPartyActions().accept(ben, anna.getUUID()), "a party");
        Vec3 home = ben.position();
        QuestObjective finish = new QuestObjective("finish", QuestObjective.Type.FINISH_DUNGEON, dungeon.getId().toString(), 1);
        finish.setGuide("0,64,0");
        var guide = mod.getQuestWorldTracker().guide();
        helper.assertTrue(guide.spotOf(anna, finish).isPresent(), "outside, the quest shows the way to the door");
        dungeons(helper).open(anna, dungeon.getId().toString());
        dungeons(helper).act(anna, Action.START, dungeon.getId().toString(), "normal");
        helper.assertTrue(dungeons(helper).running().isEmpty(), "it waits for Ben");
        helper.assertTrue(dungeons(helper).answer(ben, true), "Ben comes along");
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(isIn(helper, anna, dungeon) && isIn(helper, ben, dungeon), "both are in it");
            helper.assertTrue(enemies(anna).size() == 3, "for two players two zombies become three, " + enemies(anna).size());
        }).thenExecute(() -> {
            helper.assertTrue(anna.getInventory().countItem(Items.EMERALD) == 0, "Anna has paid");
            helper.assertTrue(guide.spotOf(anna, finish).isEmpty(), "inside, the quest does not send her out again");
            anna.setInvulnerable(false);
            anna.hurt(anna.damageSources().mobAttack(enemies(anna).getFirst()), 5);
            helper.assertTrue(anna.getHealth() == anna.getMaxHealth(), "nobody is hurt while the place loads");
            anna.setInvulnerable(true);
            anna.snapTo(anna.position().add(3, 0, 0));
            kill(ben);
            helper.assertTrue(ben.isAlive(), "nobody dies in a dungeon");
            enemies(anna).forEach(enemy -> hit(enemy, anna));
        }).thenWaitUntil(() -> helper.assertTrue(line(helper).contains("tripwire_hook") || line(helper).contains("Tripwire"),
                "the second room wants the key: " + line(helper))).thenExecuteAfter(15, () -> {
            click(anna, inLand(anna, 249, 65, 252));
            helper.assertTrue(!block(anna, 256, 64, 260).isAir(), "without the key nothing opens");
            anna.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TRIPWIRE_HOOK));
            click(anna, inLand(anna, 249, 65, 252));
        }).thenWaitUntil(() -> {
            helper.assertTrue(block(anna, 256, 64, 260).isAir(), "the gate is open");
            helper.assertTrue(anna.getMainHandItem().isEmpty(), "the key is used up");
            helper.assertTrue(enemies(anna).size() == 1, "the keeper comes alone");
        }).thenExecute(() -> {
            kill(ben);
        }).thenIdle(3).thenExecute(() -> {
            helper.assertTrue(ben.position().distanceTo(Vec3.atLowerCornerOf(inLand(ben, 252, 65, 255))) < 1.5,
                    "Ben is back at the checkpoint, " + ben.position());
            enemies(anna).forEach(enemy -> hit(enemy, anna));
        }).thenWaitUntil(() -> helper.assertTrue(block(anna, 256, 65, 261).is(Blocks.CHEST), "the chest is there")).thenExecute(() -> {
            for (ServerPlayer one : List.of(anna, ben)) {
                helper.assertTrue(one.getInventory().countItem(Items.EMERALD) == 0, "nothing before the chest is opened");
                click(one, inLand(one, 256, 65, 261));
                click(one, inLand(one, 256, 65, 261));
                helper.assertTrue(one.getInventory().countItem(Items.EMERALD) == 3, "everybody gets their own, once");
                helper.assertTrue(mod.getApplicationService().meetsConditions(one.getUUID(), List.of(new DialogueCondition(
                        DialogueCondition.Type.DUNGEON, dungeon.getId() + "#normal", ">=", "1"))), "conditions know it");
            }
            helper.assertTrue(dungeons(helper).leave(anna) && dungeons(helper).leave(ben), "they go home");
            helper.assertTrue(ben.level() == helper.getLevel() && ben.position().distanceTo(home) < 0.1, "to where they came from");
        }).thenWaitUntil(() -> helper.assertTrue(dungeons(helper).running().isEmpty(), "the copy is gone")).thenExecute(() -> {
            // Again: there is no chest left today, and nothing of the first run.
            dungeons(helper).open(ben, dungeon.getId().toString());
            dungeons(helper).act(ben, Action.ALONE, dungeon.getId().toString(), "normal");
        }).thenWaitUntil(() -> helper.assertTrue(isIn(helper, ben, dungeon) && !block(ben, 256, 64, 260).isAir()
                && block(ben, 256, 65, 261).isAir(), "a fresh copy")).thenExecute(() -> {
            helper.assertTrue(ben.getInventory().countItem(Items.EMERALD) == 1, "he paid again");
            dungeons(helper).end(ben, EventState.Result.WON);
        }).thenIdle(5).thenExecute(() -> {
            click(ben, inLand(ben, 256, 65, 261));
            helper.assertTrue(ben.getInventory().countItem(Items.EMERALD) == 1, "his chest of today is used up");
            end(helper, dungeon, anna, ben);
        }).thenSucceed();
    }

    /** One copy for two players who do not know each other. */
    @GameTest(template = TEMPLATE, timeoutTicks = 6000, batch = "dungeon_line")
    public static void othersWaitInLine(GameTestHelper helper) {
        Dungeon dungeon = new Dungeon(id("line"), "Line");
        Building building = Workshop.startSmall(dungeon);
        dungeon.setMaxCopies(1);
        dungeon.getDifficulties().getFirst().setLives(1);
        DungeonDifficulty hard = new DungeonDifficulty("hard", "Hard");
        hard.setAfterPrevious(true);
        dungeon.getDifficulties().add(hard);
        save(helper, dungeon, building);
        ServerPlayer first = player(helper, "First"), second = player(helper, "Second");
        for (ServerPlayer one : List.of(first, second)) {
            dungeons(helper).open(one, dungeon.getId().toString());
            dungeons(helper).act(one, Action.START, dungeon.getId().toString(), "hard");
            helper.assertTrue(dungeons(helper).waiting().isEmpty(), "hard comes after normal");
            dungeons(helper).act(one, Action.START, dungeon.getId().toString(), "normal");
        }
        helper.assertTrue(dungeons(helper).waiting().size() == 1, "the second waits");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(isIn(helper, first, dungeon), "the first is in it"))
                .thenIdle(30).thenExecute(() -> {
                    helper.assertTrue(second.level() == helper.getLevel(), "the second still waits at home");
                    kill(first);
                }).thenWaitUntil(() -> {
                    helper.assertTrue(first.level() == helper.getLevel(), "with the last life it is lost, and the first is home");
                    dungeons(helper).answer(second, true); // whoever waited long is asked first
                    helper.assertTrue(isIn(helper, second, dungeon), "then it is the turn of the second");
                }).thenExecute(() -> {
                    helper.assertTrue(dungeons(helper).leave(second), "goes home");
                    helper.assertTrue(dungeons(helper).goBackIn(second) && isIn(helper, second, dungeon), "and back in");
                    dungeons(helper).leave(second);
                    helper.assertTrue(dungeons(helper).leave(second), "gives it up");
                    helper.assertTrue(!dungeons(helper).goBackIn(second), "for good");
                }).thenWaitUntil(() -> helper.assertTrue(dungeons(helper).running().isEmpty(), "nobody holds the copy any more"))
                .thenExecute(() -> end(helper, dungeon, first, second)).thenSucceed();
    }

    /** An owner builds, places an NPC and a monster, saves, and finds it all in the copy that players get. */
    @GameTest(template = TEMPLATE, timeoutTicks = 9000, batch = "dungeon_build")
    public static void whatTheOwnerBuildsIsInTheNextCopy(GameTestHelper helper) {
        Dungeon dungeon = new Dungeon(id("built"), "Built");
        save(helper, dungeon, Workshop.startSmall(dungeon));
        NpcDefinition keeper = new NpcDefinition(id("keeper"), "Keeper");
        var service = mod(helper).getApplicationService();
        service.deleteNpc(keeper.getId());
        service.createNpc(keeper);
        ServerPlayer owner = player(helper, "Owner");
        // Whoever has no right to build is sent home once a second.
        makeOperator(owner);
        Workshop workshop = dungeons(helper).workshop();
        helper.assertTrue(workshop.visit(owner, dungeon).isEmpty(), "goes to the building");
        BlockPos[] guest = new BlockPos[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(DungeonLand.isDungeon(owner.level()), "is there")).thenExecute(() -> {
            ServerLevel level = owner.level();
            // A hall further away, beyond what was built so far.
            BlockPos far = inLand(owner, 300, 64, 256);
            for (BlockPos pos : BlockPos.betweenClosed(far, far.offset(4, 0, 4))) level.setBlockAndUpdate(pos, Blocks.OAK_PLANKS.defaultBlockState());
            level.setBlockAndUpdate(far.above(), Blocks.CHEST.defaultBlockState());
            ((ChestBlockEntity) level.getBlockEntity(far.above())).setItem(3, new ItemStack(Items.TRIPWIRE_HOOK));
            StoryNpcEntity npc = StoryNpcRegistry.STORY_NPC.get().create(level, EntitySpawnReason.COMMAND);
            npc.setDefinitionId(keeper.getId().toString());
            npc.snapTo(Vec3.atBottomCenterOf(far.offset(2, 1, 2)));
            level.addFreshEntity(npc);
            Mob husk = net.minecraft.world.entity.EntityType.HUSK.create(level, EntitySpawnReason.COMMAND);
            husk.snapTo(Vec3.atBottomCenterOf(inLand(owner, 250, 65, 260)));
            level.addFreshEntity(husk);
            helper.assertTrue(husk.isNoAi(), "nobody walks around while somebody builds");
            husk.hurt(husk.damageSources().generic(), 1000);
            helper.assertTrue(husk.isAlive(), "and nobody is hurt");
            guest[0] = far;
            helper.assertTrue(workshop.save(helper.getLevel().getServer(), dungeon.getId(), saver(helper), true, owner).isEmpty(), "saved");
        }).thenWaitUntil(() -> {
            Dungeon now = mod(helper).getRegistry().getDungeon(dungeon.getId()).orElseThrow();
            helper.assertTrue(now.getPeople().size() == 1, "the file has the NPC");
            helper.assertTrue(!workshop.isOpen(dungeon.getId()), "the building is closed");
            helper.assertTrue(owner.level() == helper.getLevel(), "and the owner is home");
        }).thenExecute(() -> {
            Dungeon now = mod(helper).getRegistry().getDungeon(dungeon.getId()).orElseThrow();
            now.setRooms(List.of());
            helper.assertTrue(saver(helper).save(now).isEmpty(), "without rooms");
            helper.assertTrue(dungeons(helper).tryOut(owner, now, "normal").isEmpty(), "tries it");
        }).thenWaitUntil(() -> {
            helper.assertTrue(isIn(helper, owner, dungeon), "is in a copy");
            BlockPos far = inLand(owner, 300, 64, 256);
            helper.assertTrue(owner.level().getBlockState(far.offset(4, 0, 4)).is(Blocks.OAK_PLANKS), "with the new hall");
            helper.assertTrue(owner.level().getBlockEntity(far.above()) instanceof ChestBlockEntity chest
                    && chest.getItem(3).is(Items.TRIPWIRE_HOOK), "and what is in the chest");
            helper.assertTrue(owner.level().getEntitiesOfClass(StoryNpcEntity.class, new AABB(far).inflate(8)).size() == 1, "one keeper");
            helper.assertTrue(enemies(owner).size() == 1 && !enemies(owner).getFirst().isNoAi(), "and a husk who moves");
        }).thenIdle(80).thenExecute(() -> {
            helper.assertTrue(!dungeons(helper).running().isEmpty(), "it goes on as long as an enemy is left");
            enemies(owner).forEach(enemy -> hit(enemy, owner));
        }).thenWaitUntil(() -> helper.assertTrue(line(helper).contains("Done"), "then it is won: " + line(helper))).thenExecute(() -> {
            helper.assertTrue(!mod(helper).getApplicationService().meetsConditions(owner.getUUID(), List.of(new DialogueCondition(
                    DialogueCondition.Type.DUNGEON, dungeon.getId().toString(), ">=", "1"))), "but a try counts for nothing");
            helper.getLevel().getServer().getPlayerList().deop(owner.nameAndId());
            end(helper, dungeon, owner);
            service.deleteNpc(keeper.getId());
        }).thenSucceed();
    }

    /** A boss waits until somebody comes near, so its faction may well be a friendly one. */
    @GameTest(template = TEMPLATE, timeoutTicks = 6000, batch = "dungeon_boss")
    public static void aBossOfAnyFactionHasToBeBeaten(GameTestHelper helper) {
        Dungeon dungeon = new Dungeon(id("throne"), "Throne");
        Building building = Workshop.startSmall(dungeon);
        NpcDefinition boss = new NpcDefinition(id("king"), "King"), guide = new NpcDefinition(id("guide"), "Guide");
        boss.setBoss(new BossFight());
        var service = mod(helper).getApplicationService();
        for (NpcDefinition one : List.of(boss, guide)) {
            service.deleteNpc(one.getId());
            service.createNpc(one);
        }
        dungeon.getRooms().getFirst().setEnemies(List.of());
        dungeon.setPeople(List.of(new DungeonPerson(boss.getId(), new DungeonSpot(256.5, 65, 260.5, 180)),
                new DungeonPerson(guide.getId(), new DungeonSpot(254.5, 65, 252.5, 0))));
        save(helper, dungeon, building);
        ServerPlayer player = player(helper, "Hero");
        helper.assertTrue(dungeons(helper).tryOut(player, dungeon, "normal").isEmpty(), "goes in");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(isIn(helper, player, dungeon) && king(player, boss).size() == 1,
                "the king is there")).thenIdle(80).thenExecute(() -> {
            helper.assertTrue(!line(helper).contains("Done"), "the room is not done while the king lives: " + line(helper));
            hit(king(player, boss).getFirst(), player);
        }).thenWaitUntil(() -> helper.assertTrue(line(helper).contains("Done"), "without him it is, though the guide lives: " + line(helper)))
                .thenExecute(() -> {
                    end(helper, dungeon, player);
                    for (NpcDefinition one : List.of(boss, guide)) service.deleteNpc(one.getId());
                }).thenSucceed();
    }

    /** A copy of something in the world, and a server that stops while somebody plays. */
    @GameTest(template = TEMPLATE, timeoutTicks = 6000, batch = "dungeon_restart")
    public static void aHouseBecomesADungeonAndARestartBringsPlayersHome(GameTestHelper helper) throws IOException {
        WorkGameTests.ground(helper);
        BlockPos from = WorkGameTests.at(helper, new BlockPos(2, 0, 2)), to = WorkGameTests.at(helper, new BlockPos(12, 4, 12));
        helper.getLevel().setBlockAndUpdate(from, Blocks.GOLD_BLOCK.defaultBlockState());
        Dungeon dungeon = new Dungeon(id("house"), "House");
        ServerPlayer player = player(helper, "Guest");
        Vec3 home = player.position();
        Building building = Workshop.startFrom(dungeon, helper.getLevel(), new RegionArea(from.getX(), from.getY(), from.getZ(),
                to.getX(), to.getY(), to.getZ()), Vec3.atBottomCenterOf(from.offset(3, 1, 3)), 90);
        DungeonRoom wait = new DungeonRoom();
        wait.setGoal(DungeonRoom.Goal.SURVIVE);
        wait.setSeconds(60);
        dungeon.setRooms(List.of(wait));
        save(helper, dungeon, building);
        MinecraftServer server = helper.getLevel().getServer();
        helper.assertTrue(dungeons(helper).tryOut(player, dungeon, "normal").isEmpty(), "goes in");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(isIn(helper, player, dungeon), "is in it")).thenExecute(() -> {
            BlockPos corner = player.blockPosition().offset(-3, -1, -3);
            helper.assertTrue(player.level().getBlockState(corner).is(Blocks.GOLD_BLOCK), "in the same corner of the same house");
            dungeons(helper).close();
            dungeons(helper).open(server.getWorldPath(LevelResource.ROOT).resolve("storynpcs").resolve("dungeon_copies"));
            helper.assertTrue(dungeons(helper).running().isEmpty(), "nobody plays after a restart");
        }).thenWaitUntil(() -> helper.assertTrue(player.level() == helper.getLevel() && player.position().distanceTo(home) < 0.1,
                "the player is brought home")).thenExecute(() -> end(helper, dungeon, player)).thenSucceed();
    }

    /** Nobody sends operators home while they look around, but one who played and joins again wants to go home as well. */
    @GameTest(template = TEMPLATE, timeoutTicks = 6000, batch = "dungeon_operator")
    public static void anOperatorComesHomeAfterARestart(GameTestHelper helper) {
        Dungeon dungeon = new Dungeon(id("operator"), "Operator");
        save(helper, dungeon, Workshop.startSmall(dungeon));
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer owner = player(helper, "Operator");
        makeOperator(owner);
        Vec3 home = owner.position();
        ServerPlayer[] again = new ServerPlayer[1];
        helper.assertTrue(dungeons(helper).tryOut(owner, dungeon, "normal").isEmpty(), "goes in");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(isIn(helper, owner, dungeon), "is in it")).thenExecute(() -> {
            WorkGameTests.leave(owner);
            dungeons(helper).close();
            dungeons(helper).open(server.getWorldPath(LevelResource.ROOT).resolve("storynpcs").resolve("dungeon_copies"));
            again[0] = joinAgain(helper, owner);
        }).thenWaitUntil(() -> helper.assertTrue(again[0].level() == helper.getLevel()
                && again[0].position().distanceTo(home) < 0.1, "is home, " + again[0].position())).thenExecute(() -> {
            server.getPlayerList().deop(again[0].nameAndId());
            end(helper, dungeon, again[0]);
        }).thenSucceed();
    }

    // ---- helpers ----

    private static NamespacedId id(String name) { return NamespacedId.of("storynpcs:test/dungeon_" + name); }

    /** The command of the game makes operators of level 0 on a server that runs tests. */
    private static void makeOperator(ServerPlayer player) {
        player.level().getServer().getPlayerList().getOps().add(
                new ServerOpListEntry(player.nameAndId(), LevelBasedPermissionSet.OWNER, false));
        if (!Right.DUNGEONS.has(player)) throw new IllegalStateException(player + " has no right to build dungeons");
    }

    private static StoryNpcs mod(GameTestHelper helper) { return StoryNpcsAccess.require(helper.getLevel()); }

    private static Dungeons dungeons(GameTestHelper helper) { return mod(helper).getDungeons(); }

    private static Workshop.Saver saver(GameTestHelper helper) {
        var service = mod(helper).getApplicationService();
        return dungeon -> {
            var result = service.saveDungeon(new MutationRequest("dungeon.replace", "console", "dungeon.mutate",
                    dungeon.getId(), service.currentRevision("dungeon", dungeon.getId()), UUID.randomUUID(), 2), dungeon);
            helper.assertTrue(result.applied(), result.formatReport());
            return Optional.empty();
        };
    }

    /** The server for game tests has only the dimensions of Minecraft; a real one reads ours from the data of the mod. */
    static void addDimension(MinecraftServer server, ResourceKey<Level> dimension) {
        if (server.getLevel(dimension) != null) return;
        var file = dimension.identifier().withPath(path -> "dimension/" + path + ".json");
        try (var in = server.getResourceManager().getResourceOrThrow(file).openAsReader()) {
            LevelStem stem = LevelStem.CODEC.parse(server.registryAccess().createSerializationContext(JsonOps.INSTANCE),
                    JsonParser.parseReader(in)).getOrThrow();
            var storage = MinecraftServer.class.getDeclaredField("storageSource");
            storage.setAccessible(true);
            var data = server.getWorldData();
            server.forgeGetWorldMap().put(dimension, new ServerLevel(server, Util.backgroundExecutor(),
                    (LevelStorageSource.LevelStorageAccess) storage.get(server), new DerivedLevelData(data, data.overworldData()),
                    dimension, stem, false, 0, List.of(), false));
            server.markWorldsDirty();
            NeoForge.EVENT_BUS.post(new LevelEvent.Load(server.getLevel(dimension)));
        } catch (IOException | ReflectiveOperationException e) {
            throw new IllegalStateException("the dimension " + dimension.identifier() + " could not be made", e);
        }
    }

    private static void save(GameTestHelper helper, Dungeon dungeon, Building building) {
        addDimension(helper.getLevel().getServer(), DungeonLand.NIGHT);
        helper.onEachTick(() -> LockSupport.parkNanos(2_000_000)); // else 6000 ticks can pass before a copy is loaded
        WorkGameTests.ground(helper);
        helper.assertTrue(dungeon.validate().isValid(), dungeon.validate().formatReport());
        helper.assertTrue(dungeons(helper).workshop().write(dungeon, building, saver(helper)).isEmpty(), "written");
    }

    private static void end(GameTestHelper helper, Dungeon dungeon, ServerPlayer... players) {
        for (ServerPlayer player : players) {
            dungeons(helper).end(player, EventState.Result.NONE);
            mod(helper).getPartyActions().leave(player);
        }
        var service = mod(helper).getApplicationService();
        service.deleteDungeon(new MutationRequest("dungeon.delete", "console", "dungeon.delete", dungeon.getId(),
                service.currentRevision("dungeon", dungeon.getId()), UUID.randomUUID(), 2));
        dungeons(helper).forget(helper.getLevel().getServer(), dungeon.getId());
        helper.assertTrue(!dungeons(helper).hasBuilding(dungeon.getId()), "its building is gone with it");
        for (ServerPlayer player : players) WorkGameTests.leave(player);
    }

    private static boolean isIn(GameTestHelper helper, ServerPlayer player, Dungeon dungeon) {
        return dungeons(helper).dungeonOf(player).filter(dungeon.getId()::equals).isPresent();
    }

    /** What the staff reads about the only copy. */
    private static String line(GameTestHelper helper) {
        var running = dungeons(helper).running();
        return running.isEmpty() ? "nothing" : running.getFirst().line().toString();
    }

    private static List<Monster> enemies(ServerPlayer player) {
        return player.level().getEntitiesOfClass(Monster.class, player.getBoundingBox().inflate(40), Mob::isAlive);
    }

    private static List<StoryNpcEntity> king(ServerPlayer player, NpcDefinition boss) {
        return player.level().getEntitiesOfClass(StoryNpcEntity.class, player.getBoundingBox().inflate(40),
                npc -> npc.isAlive() && boss.getId().toString().equals(npc.getDefinitionId()));
    }

    private static BlockPos inLand(ServerPlayer player, int x, int y, int z) {
        BlockPos corner = DungeonLand.cornerNear(player.getX(), player.getZ());
        return new BlockPos(corner.getX() + x, y, corner.getZ() + z);
    }

    private static net.minecraft.world.level.block.state.BlockState block(ServerPlayer player, int x, int y, int z) {
        return player.level().getBlockState(inLand(player, x, y, z));
    }

    private static void click(ServerPlayer player, BlockPos at) {
        CommonHooks.onRightClickBlock(player, InteractionHand.MAIN_HAND, at,
                new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
    }

    private static void kill(ServerPlayer player) {
        player.setInvulnerable(false);
        // No client is there to say that it has seen the new dimension.
        player.hasChangedDimension();
        player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        player.hurt(player.damageSources().genericKill(), Float.MAX_VALUE);
    }

    private static void hit(Mob enemy, ServerPlayer player) {
        enemy.invulnerableTime = 0;
        enemy.hurt(player.damageSources().playerAttack(player), 1000);
    }

    private static ServerPlayer joinAgain(GameTestHelper helper, ServerPlayer player) {
        return RankingGameTests.player(helper, player.getGameProfile().name(), player.getUUID());
    }

    private static ServerPlayer player(GameTestHelper helper, String name) {
        ServerPlayer player = EventGameTests.player(helper, name, name.length() % 8);
        player.setHealth(player.getMaxHealth());
        return player;
    }
}
