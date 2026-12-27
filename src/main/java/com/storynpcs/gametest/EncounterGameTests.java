package com.storynpcs.gametest;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.entity.SavedTags;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.runtime.Footway;
import com.storynpcs.runtime.job.NpcJobRuntime;
import com.storynpcs.runtime.job.SummonerWork;
import com.storynpcs.StoryNpcsAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

import java.util.List;

import static com.storynpcs.gametest.QuestStepGameTests.count;
import static com.storynpcs.gametest.QuestStepGameTests.isDone;
import static com.storynpcs.gametest.QuestStepGameTests.quest;

/** Steps in which players escort or defend somebody. */
public final class EncounterGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";
    private static final BlockPos START = new BlockPos(3, 1, 12);
    private static final BlockPos GOAL = new BlockPos(14, 1, 1);

    private EncounterGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 600, batch = "escort_arrives")
    public static void anEscortedNpcWalksWithTheParty(GameTestHelper helper) {
        ServerPlayer leader = begin(helper, "Guide");
        ServerPlayer friend = QuestStepGameTests.player(helper, "Second");
        ServerPlayer stranger = QuestStepGameTests.player(helper, "Passerby");
        StoryNpcEntity mira = WorkGameTests.npc(helper, "mira", START, def -> {});
        put(helper, leader, START);
        put(helper, friend, START.offset(1, 0, 1));
        put(helper, stranger, START);
        PartyGameTests.party(helper, StoryNpcsAccess.mod(mira), leader, friend);
        NamespacedId quest = escort(helper, "arrives", mira, "minecraft:mooshroom");
        QuestStepGameTests.start(helper, leader, quest);
        QuestStepGameTests.start(helper, friend, quest);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(copies(mira).size() == 1, "one copy for the party"))
                .thenExecute(() -> {
                    StoryNpcEntity copy = copies(mira).getFirst();
                    helper.assertTrue(mira.isHiddenFrom(leader) && mira.isHiddenFrom(friend), "they see her once");
                    helper.assertFalse(mira.isHiddenFrom(stranger), "she still stands there for others");
                    helper.assertFalse(copy.isHiddenFrom(leader), "the one who walks along is seen");
                    float health = copy.getHealth();
                    copy.hurt(leader.damageSources().playerAttack(leader), 5);
                    helper.assertTrue(copy.getHealth() == health, "players cannot hurt her");
                    put(helper, leader, GOAL);
                    put(helper, friend, GOAL);
                    friend.setInvulnerable(false);
                    friend.kill(helper.getLevel());
                    helper.assertTrue(friend.isDeadOrDying(), "one of them falls on the way");
                })
                .thenWaitUntil(() -> helper.assertTrue(isDone(leader, quest) && isDone(friend, quest), "both have helped"))
                .thenExecute(() -> {
                    helper.assertTrue(copies(mira).isEmpty() && mira.isAlive(), "only the copy has left");
                    helper.assertFalse(mira.isHiddenFrom(leader), "and she can be seen again");
                    helper.assertTrue(called(helper, EntityType.MOOSHROOM).isEmpty(), "no enemy stays behind");
                    end(helper, leader, friend, stranger);
                });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600, batch = "escort_ambush")
    public static void anEscortIsAttackedAndCanBeTriedAgain(GameTestHelper helper) {
        ServerPlayer player = begin(helper, "Guard");
        StoryNpcEntity mira = WorkGameTests.npc(helper, "tara", START, def -> {});
        put(helper, player, START);
        NamespacedId quest = escort(helper, "ambush", mira, "minecraft:panda");
        QuestStepGameTests.start(helper, player, quest);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(copies(mira).size() == 1, "she comes along"))
                // Not yet at the goal, but more than half of the way.
                .thenExecute(() -> put(helper, player, new BlockPos(11, 1, 4)))
                .thenWaitUntil(() -> helper.assertTrue(called(helper, EntityType.PANDA).size() == 2, "two attack"))
                .thenExecute(() -> {
                    StoryNpcEntity copy = copies(mira).getFirst();
                    copy.hurt(copy.damageSources().mobAttack(called(helper, EntityType.PANDA).getFirst()), 100_000);
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertTrue(copies(mira).isEmpty(), "she is gone");
                    helper.assertTrue(called(helper, EntityType.PANDA).isEmpty(), "and so are they");
                    helper.assertTrue(mira.isAlive() && !isDone(player, quest), "nothing is lost for good");
                    put(helper, player, START);
                })
                .thenWaitUntil(() -> helper.assertTrue(copies(mira).size() == 1, "she comes along once more"))
                .thenExecute(() -> end(helper, player));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600, batch = "escort_portal")
    public static void anEscortGoesThroughAPortalWithThePlayer(GameTestHelper helper) {
        ServerPlayer player = begin(helper, "Traveler");
        StoryNpcEntity mira = WorkGameTests.npc(helper, "nora", START, def -> {});
        put(helper, player, START);
        NamespacedId quest = escort(helper, "portal", mira, "minecraft:panda");
        QuestStepGameTests.start(helper, player, quest);
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        BlockPos there = new BlockPos(8, 90, 8);
        for (BlockPos pos : BlockPos.betweenClosed(there.offset(-6, -1, -6), there.offset(6, 4, 6))) {
            nether.setBlockAndUpdate(pos, (pos.getY() < there.getY() ? Blocks.STONE : Blocks.AIR).defaultBlockState());
        }
        Vec3 arrival = Vec3.atBottomCenterOf(there);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(copies(mira).size() == 1, "she comes along"))
                .thenExecute(() -> {
                    StoryNpcEntity copy = copies(mira).getFirst();
                    helper.assertTrue(copy.teleport(new TeleportTransition(helper.getLevel(), copy.position().add(0, 0.5, 0),
                            Vec3.ZERO, 0, 0, TeleportTransition.DO_NOTHING)) != null, "a command can move her");
                    helper.assertTrue(copy.teleport(new TeleportTransition(nether, arrival,
                            Vec3.ZERO, 0, 0, TeleportTransition.DO_NOTHING)) == null, "she does not walk into a portal alone");
                    player.teleport(new TeleportTransition(nether, arrival, Vec3.ZERO, 0, 0,
                            TeleportTransition.DO_NOTHING));
                    helper.assertTrue(player.level() == nether, "the player goes first");
                })
                .thenWaitUntil(() -> helper.assertTrue(copies(mira).isEmpty(), "she follows"))
                .thenIdle(60)
                .thenExecute(() -> {
                    // Players without a client load no chunks, so nobody can be looked up over there.
                    helper.assertTrue(copies(mira).isEmpty() && mira.isHiddenFrom(player), "and the way goes on");
                    end(helper, player);
                });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 1400, batch = "defend")
    public static void aDefendedNpcFallsButDoesNotDie(GameTestHelper helper) {
        ServerPlayer player = begin(helper, "Defender");
        ServerPlayer stranger = QuestStepGameTests.player(helper, "Helper");
        StoryNpcEntity guard = WorkGameTests.npc(helper, "gate_guard", new BlockPos(8, 1, 8), def -> {});
        put(helper, player, new BlockPos(8, 1, 10));
        put(helper, stranger, new BlockPos(10, 1, 8));
        var step = new QuestObjective("gate", QuestObjective.Type.DEFEND, guard.getDefinitionId(), 2);
        step.setEnemies(List.of("minecraft:ocelot"));
        step.setEnemyCount(2);
        NamespacedId quest = quest(helper, "defend", q -> {}, step);
        QuestStepGameTests.start(helper, player, quest);
        QuestStepGameTests.start(helper, stranger, quest);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(called(helper, EntityType.OCELOT).size() == 2, "the first wave"))
                .thenExecute(() -> {
                    helper.assertTrue(SummonerWork.isLeftover(called(helper, EntityType.OCELOT).getFirst()),
                            "they would not come back from disk");
                    beat(helper, player);
                })
                .thenWaitUntil(() -> helper.assertTrue(count(player, quest, "gate") == 1
                        && count(stranger, quest, "gate") == 1, "it counts for all who are there"))
                .thenWaitUntil(() -> helper.assertTrue(called(helper, EntityType.OCELOT).size() == 2, "the second wave"))
                .thenExecute(() -> guard.hurt(guard.damageSources().mobAttack(
                        called(helper, EntityType.OCELOT).getFirst()), 100_000))
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertTrue(guard.isAlive() && guard.getHealth() == guard.getMaxHealth(), "the guard lives");
                    helper.assertTrue(called(helper, EntityType.OCELOT).isEmpty(), "the attackers have left");
                    helper.assertTrue(count(player, quest, "gate") == 1, "the first wave stays won");
                })
                .thenWaitUntil(() -> helper.assertTrue(called(helper, EntityType.OCELOT).size() == 2, "the next try"))
                .thenExecute(() -> beat(helper, player))
                .thenWaitUntil(() -> helper.assertTrue(isDone(player, quest) && isDone(stranger, quest), "done"))
                .thenExecute(() -> {
                    helper.assertTrue(guard.getQuestPart() == null, "the guard lives on as before");
                    end(helper, player, stranger);
                });
    }

    /** Who stands on a roof without stairs can neither attack nor be beaten, and the wave would never end. */
    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "enemies_on_roofs")
    public static void enemiesComeWhereAWayLeadsToThePlayers(GameTestHelper helper) {
        ServerPlayer player = begin(helper, "Keeper");
        for (int x = 0; x < 15; x += 4) {
            for (int z = 0; z < 15; z += 2) {
                for (int y = 1; y <= 4; y++) WorkGameTests.set(helper, new BlockPos(x, y, z), Blocks.STONE);
            }
        }
        BlockPos middle = WorkGameTests.at(helper, new BlockPos(9, 1, 9));
        Mob husk = EntityType.HUSK.create(helper.getLevel(), EntitySpawnReason.COMMAND);
        BlockPos roof = WorkGameTests.at(helper, new BlockPos(8, 5, 8));
        helper.assertFalse(Footway.leads(husk, roof, middle), "no way down from a pillar");
        helper.assertTrue(Footway.leads(husk, WorkGameTests.at(helper, new BlockPos(2, 1, 2)), middle), "a way between them");
        BlockPos far = middle.offset(40, 0, 0);
        helper.getLevel().getChunk(far); // a path is looked for only to ground that is loaded
        helper.assertFalse(Footway.setsOut(husk, roof, far), "nor to a place far away");
        helper.assertTrue(Footway.setsOut(husk, WorkGameTests.at(helper, new BlockPos(2, 1, 2)), far), "but from the ground");
        var sight = husk.getAttribute(Attributes.FOLLOW_RANGE);
        sight.setBaseValue(3);
        helper.assertTrue(Footway.leads(husk, WorkGameTests.at(helper, new BlockPos(2, 1, 2)), middle)
                && sight.getBaseValue() == 3, "also for one who sees only three blocks");
        for (int i = 0; i < 60; i++) {
            BlockPos place = SummonerWork.findPlace(helper.getLevel(), middle, husk, 2, 5);
            helper.assertTrue(place != null && place.getY() == middle.getY(), "on the ground, not at " + place);
        }
        end(helper, player);
    }

    private static NamespacedId escort(GameTestHelper helper, String name, StoryNpcEntity npc, String enemy) {
        var step = new QuestObjective("way", QuestObjective.Type.ESCORT_NPC, npc.getDefinitionId(), 1);
        BlockPos goal = WorkGameTests.at(helper, GOAL);
        step.setDestination(goal.getX() + "," + goal.getY() + "," + goal.getZ() + ",3");
        step.setEnemies(List.of(enemy));
        step.setEnemyCount(2);
        return quest(helper, "escort_" + name, q -> {}, step);
    }

    private static ServerPlayer begin(GameTestHelper helper, String name) {
        WorkGameTests.ground(helper);
        helper.getLevel().getEntitiesOfClass(Mob.class, WorkGameTests.area(helper)).forEach(Mob::discard);
        return QuestStepGameTests.player(helper, name);
    }

    private static void put(GameTestHelper helper, ServerPlayer player, BlockPos pos) {
        player.snapTo(Vec3.atBottomCenterOf(WorkGameTests.at(helper, pos)));
        player.setOnGround(true);
    }

    private static List<StoryNpcEntity> copies(StoryNpcEntity npc) {
        return npc.level().getEntitiesOfClass(StoryNpcEntity.class, npc.getBoundingBox().inflate(48),
                other -> other != npc && other.isAlive() && npc.getDefinitionId().equals(other.getDefinitionId()));
    }

    private static List<? extends Mob> called(GameTestHelper helper, EntityType<? extends Mob> type) {
        return helper.getLevel().getEntities(type, WorkGameTests.area(helper).inflate(48), mob -> mob.isAlive()
                && SavedTags.uuid(mob.getPersistentData(), NpcJobRuntime.JOB_SPAWNER_KEY).isPresent());
    }

    private static void beat(GameTestHelper helper, ServerPlayer player) {
        for (Mob mob : called(helper, EntityType.OCELOT)) {
            mob.hurt(player.damageSources().playerAttack(player), 100_000);
        }
    }

    private static void end(GameTestHelper helper, ServerPlayer... players) {
        for (ServerPlayer player : players) QuestStepGameTests.leave(player);
        helper.getLevel().getEntitiesOfClass(Mob.class, WorkGameTests.area(helper)).forEach(Mob::discard);
        helper.succeed();
    }
}
