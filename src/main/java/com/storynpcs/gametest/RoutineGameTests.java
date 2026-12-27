package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.job.JobConfig;
import com.storynpcs.domain.job.JobType;
import com.storynpcs.domain.role.trader.TradeListing;
import com.storynpcs.domain.role.trader.TraderRole;
import com.storynpcs.domain.routine.Activity;
import com.storynpcs.domain.routine.GameClock;
import com.storynpcs.domain.routine.Routine;
import com.storynpcs.domain.routine.RoutinePlace;
import com.storynpcs.domain.routine.RoutineStep;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.runtime.interaction.NpcRoleOpener;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.List;

import static com.storynpcs.gametest.WorkGameTests.at;
import static com.storynpcs.gametest.WorkGameTests.ground;
import static com.storynpcs.gametest.WorkGameTests.npc;
import static com.storynpcs.gametest.WorkGameTests.onlooker;

/** NPCs live by the clock of the game, which each test sets, so all have a batch of their own. */
public final class RoutineGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";
    private static final BlockPos HOME = new BlockPos(3, 1, 3);
    private static final BlockPos TAVERN = new BlockPos(11, 1, 11);
    private static final BlockPos BED = new BlockPos(11, 1, 4);

    private RoutineGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 700, batch = "routine_tavern")
    public static void twoGuestsTakeTwoChairsAndGoHomeInTheMorning(GameTestHelper helper) {
        ground(helper);
        clock(helper, "12:00");
        ServerPlayer player = onlooker(helper);
        chair(helper, TAVERN, Direction.NORTH);
        chair(helper, TAVERN.offset(2, 0, 0), Direction.SOUTH);
        StoryNpcEntity one = npc(helper, "guest_one", HOME, def -> def.setRoutine(day(work(), sit(helper))));
        StoryNpcEntity two = npc(helper, "guest_two", HOME.offset(0, 0, 3), def -> def.setRoutine(day(work(), sit(helper))));
        one.face(90);
        Vec3 home = one.position();
        double[] fastest = {0};
        Vec3[] last = {home};
        helper.onEachTick(() -> {
            fastest[0] = Math.max(fastest[0], one.position().distanceTo(last[0]));
            last[0] = one.position();
        });
        helper.startSequence()
                .thenIdle(30)
                .thenExecute(() -> {
                    helper.assertTrue(one.position().distanceTo(home) < 0.05, "at noon it stands at its place");
                    clock(helper, "19:00");
                })
                .thenWaitUntil(() -> helper.assertTrue(one.getRoutine().isResting() && two.getRoutine().isResting(), "both sit"))
                .thenIdle(25)
                .thenExecute(() -> {
                    helper.assertTrue(!one.blockPosition().equals(two.blockPosition()), "each has a chair of its own");
                    for (StoryNpcEntity guest : List.of(one, two)) {
                        var below = helper.getLevel().getBlockState(guest.blockPosition());
                        helper.assertTrue(below.getBlock() instanceof StairBlock, "on a chair, is at " + guest.position() + " on " + below);
                        float front = below.getValue(StairBlock.FACING).getOpposite().toYRot();
                        helper.assertTrue(Math.abs(net.minecraft.util.Mth.wrapDegrees(guest.yBodyRot - front)) < 1,
                                "with its back to the back of the chair, looks to " + guest.yBodyRot + " and not " + front);
                        helper.assertTrue(isSitting(guest), "it looks as if it sits");
                    }
                    helper.assertTrue(fastest[0] < 1.5, "somebody looks, so it walked; one step was " + fastest[0]);
                    clock(helper, "08:30");
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(one.position().distanceTo(home) < 0.05, "back at its place, is at " + one.position());
                    helper.assertTrue(!isSitting(one) && Math.abs(one.yBodyRot - 90) < 1, "stands and looks as before");
                })
                .thenExecute(() -> leave(helper, player))
                .thenSucceed();
    }

    /** A scene puts it somewhere while it is on its way: it stays there, instead of walking on for a moment, into a pond for example. */
    @GameTest(template = TEMPLATE, timeoutTicks = 300, batch = "routine_scene")
    public static void aSceneStopsItsWalkAtOnce(GameTestHelper helper) {
        ground(helper);
        clock(helper, "12:00");
        ServerPlayer player = onlooker(helper);
        RoutineStep tavern = new RoutineStep("18:00", Activity.STAND);
        tavern.setPlace(place(helper, TAVERN));
        StoryNpcEntity npc = npc(helper, "scene_guest", HOME, def -> def.setRoutine(day(work(), tavern)));
        Vec3 home = npc.position(), stage = Vec3.atBottomCenterOf(at(helper, HOME.offset(0, 0, 8)));
        helper.startSequence()
                .thenIdle(25)
                .thenExecute(() -> clock(helper, "19:00"))
                .thenWaitUntil(() -> helper.assertTrue(npc.position().distanceTo(home) > 2, "it is on its way"))
                .thenExecute(() -> {
                    var scene = new com.storynpcs.creator.scene.SceneDefinition();
                    scene.setId(com.storynpcs.domain.common.NamespacedId.of("gametest:stops"));
                    scene.setSteps(List.of(new com.storynpcs.creator.scene.SceneStep(0,
                            com.storynpcs.domain.common.NamespacedId.of(npc.getDefinitionId()),
                            com.storynpcs.creator.scene.SceneStep.Action.TELEPORT, stage.x + " " + stage.y + " " + stage.z, null, null)));
                    StoryNpcsAccess.mod(npc).getSceneRuntime().start(scene, helper.getLevel(), npc.blockPosition(), helper.getLevel().getGameTime());
                    helper.assertTrue(npc.getRoutine().place() == null, "nothing of its day calls it away, from the first moment on");
                })
                .thenExecuteFor(40, () -> helper.assertTrue(npc.position().distanceTo(stage) < 0.3,
                        "it stays where the scene has put it, not " + npc.position().subtract(stage) + " from there"))
                .thenExecute(() -> leave(helper, player))
                .thenSucceed();
    }

    /** An NPC sets out some minutes late. While the clock stands still those minutes never pass. */
    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "routine_still")
    public static void theDayGoesOnWhileTheClockStandsStill(GameTestHelper helper) {
        ground(helper);
        clock(helper, "12:00");
        var rules = helper.getLevel().getGameRules();
        var server = helper.getLevel().getServer();
        boolean before = rules.get(GameRules.ADVANCE_TIME);
        List<StoryNpcEntity> all = java.util.stream.IntStream.range(0, 6).mapToObj(i -> npc(helper, "still_" + i, HOME.offset(0, 0, i),
                def -> def.setRoutine(day(work(), new RoutineStep("18:00", Activity.STAND))))).toList();
        helper.startSequence()
                .thenIdle(25)
                .thenExecute(() -> {
                    rules.set(GameRules.ADVANCE_TIME, false, server);
                    clock(helper, "18:00");
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    long there = all.stream().filter(npc -> npc.getRoutine().step().getActivity() == Activity.STAND).count();
                    rules.set(GameRules.ADVANCE_TIME, before, server);
                    clock(helper, "12:00");
                    helper.assertTrue(there == all.size(), "all begin the evening, but only " + there + " do");
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 900, batch = "routine_bed")
    public static void itSleepsInItsBedAndWakesUpWhenHurt(GameTestHelper helper) {
        ground(helper);
        clock(helper, "12:00");
        ServerPlayer player = onlooker(helper);
        bed(helper);
        RoutineStep sleep = new RoutineStep("22:00", Activity.SLEEP);
        sleep.setPlace(place(helper, BED));
        StoryNpcEntity npc = npc(helper, "sleeper", HOME, def -> {
            def.setRoutine(day(work(), sleep));
            def.setJob(farmer());
        });
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> clock(helper, "23:00"))
                .thenWaitUntil(() -> helper.assertTrue(npc.isSleeping(), "it lies in bed, is at " + npc.position()))
                .thenIdle(45)
                .thenExecute(() -> {
                    helper.assertTrue(npc.isSleeping() && npc.getSleepingPos().filter(at(helper, BED)::equals).isPresent(),
                            "and stays there");
                    helper.assertTrue(helper.getLevel().getBlockState(at(helper, BED)).getValue(BedBlock.OCCUPIED),
                            "nobody else can take the bed");
                    helper.assertTrue(npc.getRoutine().refusesTalk(player), "it does not talk in its sleep");
                    npc.hurt(helper.getLevel().damageSources().playerAttack(player), 1);
                    helper.assertFalse(npc.isSleeping(), "that wakes anybody");
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertFalse(npc.isSleeping(), "it does not lie down in front of an enemy");
                    helper.assertFalse(helper.getLevel().getBlockState(at(helper, BED)).getValue(BedBlock.OCCUPIED), "the bed is free");
                    clock(helper, "08:30");
                })
                .thenWaitUntil(() -> helper.assertFalse(npc.getRoutine().isResting(), "it is up in the morning"))
                .thenExecute(() -> leave(helper, player))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400, batch = "routine_closed")
    public static void theShopIsClosedOutOfHours(GameTestHelper helper) {
        ground(helper);
        clock(helper, "12:00");
        ServerPlayer player = onlooker(helper);
        StoryNpcEntity npc = npc(helper, "keeper", HOME, def -> {
            TraderRole shop = new TraderRole();
            shop.addListing(new TradeListing("minecraft:bread", 1, "minecraft:emerald", 1));
            def.setTrader(shop);
            RoutineStep evening = sit(helper);
            evening.setPlace(null);
            def.setRoutine(day(work(), evening));
        });
        player.snapTo(npc.position().add(0, 0, -2));
        helper.startSequence()
                .thenIdle(25)
                .thenExecute(() -> {
                    helper.assertFalse(npc.getRoutine().isClosed(), "open at noon");
                    clock(helper, "19:00");
                })
                .thenWaitUntil(() -> helper.assertTrue(npc.getRoutine().isClosed(), "closed in the evening"))
                .thenExecute(() -> {
                    // The window of a shop needs a real client: sending one to this player would fail.
                    helper.assertTrue(NpcRoleOpener.open(player, npc, null), "it answers");
                    helper.assertFalse(player.hasContainerOpen(), "but nothing opens");
                })
                .thenExecute(() -> leave(helper, player))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500, batch = "routine_removed")
    public static void withoutItsRoutineItGoesBackToWhereItStood(GameTestHelper helper) {
        ground(helper);
        clock(helper, "19:00");
        ServerPlayer player = onlooker(helper);
        chair(helper, TAVERN, Direction.NORTH);
        StoryNpcEntity npc = npc(helper, "no_more", HOME, def -> { });
        Vec3 home = npc.position();
        var service = StoryNpcsAccess.mod(npc).getApplicationService();
        var id = npc.getDefinition().orElseThrow().getId();
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    service.mutateNpc(id, def -> def.setRoutine(day(work(), sit(helper))));
                    npc.applyDefinition();
                })
                .thenWaitUntil(() -> helper.assertTrue(npc.getRoutine().isResting(), "it sits"))
                .thenExecute(() -> {
                    service.mutateNpc(id, def -> def.setRoutine(null));
                    npc.applyDefinition();
                })
                .thenWaitUntil(() -> helper.assertTrue(npc.position().distanceTo(home) < 0.05 && !isSitting(npc),
                        "it stands at its old place, is at " + npc.position()))
                .thenExecute(() -> leave(helper, player))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 700, batch = "routine_rain")
    public static void aRoutineForRainAloneEndsWithTheRain(GameTestHelper helper) {
        ground(helper);
        clock(helper, "12:00");
        ServerPlayer player = onlooker(helper);
        chair(helper, TAVERN, Direction.NORTH);
        var level = helper.getLevel();
        StoryNpcEntity npc = npc(helper, "rain", HOME, def -> {
            RoutineStep inside = sit(helper);
            inside.setAt("08:00");
            inside.setWeather(RoutineStep.Weather.RAIN);
            def.setRoutine(day(inside));
        });
        Vec3 home = npc.position();
        helper.startSequence()
                .thenIdle(25)
                .thenExecute(() -> {
                    helper.assertTrue(npc.position().distanceTo(home) < 0.05, "in the sun it stands at its place");
                    rain(level, 6000);
                })
                .thenWaitUntil(() -> helper.assertTrue(npc.getRoutine().isResting(), "it sits inside"))
                .thenExecute(() -> rain(level, 0))
                .thenWaitUntil(() -> helper.assertTrue(npc.position().distanceTo(home) < 0.05 && !isSitting(npc),
                        "it is back at its place, is at " + npc.position()))
                .thenExecute(() -> leave(helper, player))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "routine_unseen")
    public static void nobodyLooksSoItIsThereAtOnce(GameTestHelper helper) {
        ground(helper);
        clock(helper, "19:00");
        chair(helper, TAVERN, Direction.NORTH);
        StoryNpcEntity npc = npc(helper, "unseen", HOME, def -> def.setRoutine(day(work(), sit(helper))));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(npc.blockPosition().equals(at(helper, TAVERN)), "it sits in its chair"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getTick() < 60, "without a walk, took " + helper.getTick());
                    npc.discard();
                    clock(helper, "12:00");
                })
                .thenSucceed();
    }

    /** The chair is taken while the first is still on its way: the second must not stand on it, or nobody could click the first. */
    @GameTest(template = TEMPLATE, timeoutTicks = 900, batch = "routine_not_on_the_chair")
    public static void whoFindsNoChairDoesNotStandOnOne(GameTestHelper helper) {
        ground(helper);
        clock(helper, "19:00");
        ServerPlayer player = onlooker(helper);
        chair(helper, TAVERN, Direction.NORTH);
        List<StoryNpcEntity> guests = List.of(
                npc(helper, "one", HOME, def -> def.setRoutine(day(work(), sit(helper)))),
                npc(helper, "two", HOME.east(), def -> def.setRoutine(day(work(), sit(helper)))));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(guests.stream().allMatch(npc -> npc.getRoutine().isResting()), "both rest"))
                .thenExecute(() -> {
                    long onIt = guests.stream().filter(npc -> npc.blockPosition().equals(at(helper, TAVERN))
                            || npc.blockPosition().equals(at(helper, TAVERN.above()))).count();
                    helper.assertTrue(onIt == 1, "one on the chair, the other beside it, but there are " + onIt);
                    leave(helper, player);
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 900, batch = "routine_one_chair")
    public static void aDefeatedGuestLeavesItsChairToTheNext(GameTestHelper helper) {
        ground(helper);
        clock(helper, "19:00");
        ServerPlayer player = onlooker(helper);
        chair(helper, TAVERN, Direction.NORTH);
        StoryNpcEntity first = npc(helper, "first", HOME, def -> def.setRoutine(day(work(), sit(helper))));
        StoryNpcEntity[] second = {null};
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(first.blockPosition().equals(at(helper, TAVERN)), "the first sits on the chair"))
                .thenExecute(() -> second[0] = npc(helper, "second", HOME, def -> def.setRoutine(day(work(), sit(helper)))))
                .thenWaitUntil(() -> helper.assertTrue(second[0].getRoutine().isResting(), "the second sits on the ground"))
                .thenExecute(() -> {
                    helper.assertFalse(second[0].blockPosition().equals(at(helper, TAVERN)), "not on top of the first");
                    first.kill(first.level() instanceof ServerLevel here ? here : null);
                })
                .thenWaitUntil(() -> helper.assertTrue(second[0].getRoutine().isResting()
                        && second[0].getY() > at(helper, TAVERN).getY() + 0.4, "the second has the chair now"))
                .thenExecute(() -> leave(helper, player))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500, batch = "routine_lone_chair")
    public static void staircasesAreNoChairs(GameTestHelper helper) {
        ground(helper);
        clock(helper, "19:00");
        ServerPlayer player = onlooker(helper);
        for (int i = 0; i < 3; i++) {
            helper.getLevel().setBlockAndUpdate(at(helper, TAVERN.offset(-1, i, i)),
                    Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH));
        }
        StoryNpcEntity npc = npc(helper, "on_the_ground", HOME, def -> def.setRoutine(day(work(), sit(helper))));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(npc.getRoutine().isResting(), "it sits"))
                .thenExecute(() -> helper.assertTrue(npc.position().distanceTo(Vec3.atBottomCenterOf(at(helper, TAVERN))) < 0.05,
                        "on the ground at the place itself, is at " + npc.position()))
                .thenExecute(() -> leave(helper, player))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400, batch = "routine_job")
    public static void handworkRestsAfterHours(GameTestHelper helper) {
        ground(helper);
        clock(helper, "12:00");
        ServerPlayer player = onlooker(helper);
        StoryNpcEntity npc = npc(helper, "hand", HOME, def -> {
            def.setJob(farmer());
            def.setRoutine(day(work(), new RoutineStep("18:00", Activity.STAND)));
        });
        var job = new com.storynpcs.domain.job.JobInstance(npc.getUUID(), farmer());
        helper.startSequence()
                .thenIdle(25)
                .thenExecute(() -> {
                    helper.assertTrue(npc.getRoutine().mayWork(job), "at noon it works");
                    clock(helper, "19:00");
                })
                .thenWaitUntil(() -> helper.assertFalse(npc.getRoutine().mayWork(job), "in the evening it does not"))
                .thenExecute(() -> leave(helper, player))
                .thenSucceed();
    }

    // ---- the set ----

    /** @param ticks 0 for a clear sky */
    private static void rain(ServerLevel level, int ticks) {
        var weather = level.getWeatherData();
        weather.setClearWeatherTime(ticks == 0 ? 6000 : 0);
        weather.setRainTime(ticks);
        weather.setRaining(ticks > 0);
        weather.setThundering(false);
    }

    static void clock(GameTestHelper helper, String time) {
        var level = helper.getLevel();
        level.getServer().clockManager().setTotalTicks(level.registryAccess().getOrThrow(WorldClocks.OVERWORLD),
                GameClock.tick(GameClock.parse(time).orElseThrow()));
    }

    private static void leave(GameTestHelper helper, ServerPlayer player) {
        clock(helper, "12:00");
        WorkGameTests.leave(player);
    }

    static Routine day(RoutineStep... steps) {
        Routine day = new Routine();
        day.setSteps(Arrays.asList(steps));
        return day;
    }

    static RoutineStep work() { return new RoutineStep("08:00", Activity.WORK); }

    private static RoutineStep sit(GameTestHelper helper) {
        RoutineStep sit = new RoutineStep("18:00", Activity.SIT);
        sit.setPlace(place(helper, TAVERN));
        return sit;
    }

    static RoutinePlace place(GameTestHelper helper, BlockPos pos) {
        Vec3 at = Vec3.atBottomCenterOf(at(helper, pos));
        return new RoutinePlace(at.x, at.y, at.z, null);
    }

    private static boolean isSitting(StoryNpcEntity npc) { return npc.getPose() == net.minecraft.world.entity.Pose.SITTING; }

    private static JobConfig farmer() {
        JobConfig job = new JobConfig();
        job.setType(JobType.FARMER);
        return job;
    }

    private static void chair(GameTestHelper helper, BlockPos pos, Direction back) {
        helper.getLevel().setBlockAndUpdate(at(helper, pos), Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, back));
    }

    private static void bed(GameTestHelper helper) {
        var foot = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST);
        helper.getLevel().setBlock(at(helper, BED.west()), foot, 18);
        helper.getLevel().setBlock(at(helper, BED), foot.setValue(BedBlock.PART, BedPart.HEAD), 18);
    }
}
