package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.ai.NpcPatrolGoal;
import com.storynpcs.ai.pathing.StoryNpcPathNavigator;
import com.storynpcs.domain.ai.Waypoint;
import com.storynpcs.domain.ai.WaypointPath;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static com.storynpcs.gametest.WorkGameTests.at;
import static com.storynpcs.gametest.WorkGameTests.leave;
import static com.storynpcs.gametest.WorkGameTests.onlooker;
import static com.storynpcs.gametest.WorkGameTests.set;

/**
 * NPCs that walk from point to point. A path may end two blocks before the
 * place it was asked for, and nobody may take that for "not there yet" for good.
 *
 * <p>The ground is larger than the test template, so every test runs in a batch
 * of its own. It stands inside the one chunk that is sure to run.
 */
@GameTestHolder(StoryNpcs.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PatrolGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";

    private PatrolGameTests() {}

    @BeforeBatch(batch = "patrol_shade")
    public static void sunshine(ServerLevel level) {
        StoryNpcsTestWorld.wake(level);
        level.setDayTime(6000);
        level.setWeatherParameters(6000, 0, false, false);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 900, batch = "patrol_laps")
    public static void patrolGoesOnFromEveryPoint(GameTestHelper helper) {
        ServerPlayer onlooker = ground(helper);
        laps(helper, onlooker, npc(helper, "laps", new BlockPos(2, 1, 2), patrol(helper, WaypointPath.PatrolMode.LOOP,
                new BlockPos(12, 1, 2), new BlockPos(12, 1, 12), new BlockPos(5, 1, 9), new BlockPos(2, 1, 2))), 4, 2);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 900, batch = "patrol_giant")
    public static void giantPatrolGoesOn(GameTestHelper helper) {
        ServerPlayer onlooker = ground(helper);
        var walk = patrol(helper, WaypointPath.PatrolMode.PING_PONG, new BlockPos(12, 1, 3), new BlockPos(3, 1, 12));
        laps(helper, onlooker, npc(helper, "giant", new BlockPos(3, 1, 3), definition -> {
            walk.accept(definition);
            definition.getDisplay().setModelSize(20);
        }), 2, 3);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 900, batch = "patrol_blocked")
    public static void patrolSkipsAPointThatWasBuiltOver(GameTestHelper helper) {
        ServerPlayer onlooker = ground(helper);
        BlockPos.betweenClosed(new BlockPos(9, 1, 5), new BlockPos(13, 3, 9)).forEach(pos ->
                set(helper, pos, Blocks.STONE));
        laps(helper, onlooker, npc(helper, "blocked", new BlockPos(2, 1, 2), patrol(helper, WaypointPath.PatrolMode.LOOP,
                new BlockPos(2, 1, 12), new BlockPos(11, 1, 7), new BlockPos(2, 1, 2))), 3, 2);
    }

    /** The way turns back on the other side of a wall that is one block thick. */
    @GameTest(template = TEMPLATE, timeoutTicks = 900, batch = "patrol_thin_walls")
    public static void nobodyGetsStuckAtTheEndOfAThinWall(GameTestHelper helper) {
        ServerPlayer onlooker = ground(helper);
        // The way round a wall must not lead into the next chunk, where nothing may be running.
        for (int side : new int[]{0, 15}) {
            BlockPos.betweenClosed(new BlockPos(0, 1, side), new BlockPos(15, 3, side)).forEach(pos -> set(helper, pos, Blocks.STONE));
        }
        BlockPos.betweenClosed(new BlockPos(5, 1, 3), new BlockPos(5, 3, 15)).forEach(pos -> set(helper, pos, Blocks.STONE));
        BlockPos.betweenClosed(new BlockPos(8, 1, 0), new BlockPos(8, 3, 12)).forEach(pos -> set(helper, pos, Blocks.STONE));
        BlockPos.betweenClosed(new BlockPos(11, 1, 3), new BlockPos(11, 3, 15)).forEach(pos -> set(helper, pos, Blocks.STONE));
        var npc = npc(helper, "thin", new BlockPos(3, 1, 7), patrol(helper, WaypointPath.PatrolMode.PING_PONG,
                new BlockPos(3, 1, 7), new BlockPos(13, 1, 7)));
        helper.onEachTick(() -> helper.assertFalse(npc.getNavigation() instanceof StoryNpcPathNavigator navigator
                && navigator.getStuckDetector().isStuck(), "it does not get on, is at " + where(helper, npc)));
        laps(helper, onlooker, npc, 2, 2);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400, batch = "patrol_shorter")
    public static void patrolGoesOnWhenItsPointsWereReplaced(GameTestHelper helper) {
        ServerPlayer onlooker = ground(helper);
        var npc = npc(helper, "shorter", new BlockPos(2, 1, 2), patrol(helper, WaypointPath.PatrolMode.LOOP,
                new BlockPos(12, 1, 2), new BlockPos(2, 1, 2), new BlockPos(5, 1, 2), new BlockPos(12, 1, 2)));
        helper.runAfterDelay(1, () -> goal(npc).setCurrentWaypointIndex(3));
        helper.runAfterDelay(5, () -> npc.getDefinition().orElseThrow().getAi().setWaypointPath(
                path(helper, WaypointPath.PatrolMode.LOOP, 0, new BlockPos(2, 1, 12), new BlockPos(12, 1, 12))));
        Vec3 there = Vec3.atBottomCenterOf(at(helper, new BlockPos(12, 1, 12)));
        helper.succeedWhen(() -> {
            helper.assertTrue(npc.position().distanceTo(there) < 2.5,
                    "it walks to the new points, is at " + where(helper, npc));
            leave(onlooker);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500, batch = "patrol_wait")
    public static void patrolWaitsAtItsPoint(GameTestHelper helper) {
        ServerPlayer onlooker = ground(helper);
        Vec3 stop = Vec3.atBottomCenterOf(at(helper, new BlockPos(10, 1, 2)));
        var npc = npc(helper, "wait", new BlockPos(2, 1, 2), definition -> {
            definition.getAi().setMovementType(NpcAi.MovementType.PATHING);
            definition.getAi().setWaypointPath(path(helper, WaypointPath.PatrolMode.LOOP, 100,
                    new BlockPos(10, 1, 2), new BlockPos(2, 1, 2)));
        });
        int[] near = {0};
        helper.onEachTick(() -> {
            if (npc.position().distanceTo(stop) < 2.5) {
                near[0]++;
            } else if (near[0] > 0) {
                helper.assertTrue(near[0] >= 100 && near[0] < 160, "it waits for five seconds, left after " + near[0] + " ticks");
                leave(onlooker);
                helper.succeed();
            }
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400, batch = "patrol_shade")
    public static void npcGetsIntoTheShade(GameTestHelper helper) {
        ServerPlayer onlooker = ground(helper);
        BlockPos.betweenClosed(new BlockPos(9, 4, 5), new BlockPos(13, 4, 9)).forEach(pos ->
                set(helper, pos, Blocks.STONE));
        var npc = npc(helper, "shade", new BlockPos(2, 1, 7), definition -> {
            definition.getAi().setSeekShade(true);
            definition.getAi().setWalkingRange(12);
        });
        helper.succeedWhen(() -> {
            helper.assertFalse(helper.getLevel().canSeeSky(npc.blockPosition()),
                    "it stands under the roof, is at " + where(helper, npc));
            leave(onlooker);
        });
    }

    // ---- fixtures ----

    /** Passes when the NPC has been near all points it can reach so many times, in turn. */
    private static void laps(GameTestHelper helper, ServerPlayer onlooker, StoryNpcEntity npc, int points, int laps) {
        int[] changes = {0};
        int[] last = {-1};
        helper.onEachTick(() -> {
            int index = goal(npc).getCurrentWaypointIndex();
            if (index != last[0]) {
                changes[0]++;
                last[0] = index;
            }
            if (changes[0] > points * laps) {
                leave(onlooker);
                helper.succeed();
            }
        });
        helper.runAfterDelay(890, () -> {
            leave(onlooker);
            helper.fail("it stopped on the way to point " + last[0] + " after "
                    + changes[0] + " points, is at " + where(helper, npc));
        });
    }

    private static NpcPatrolGoal goal(StoryNpcEntity npc) {
        return npc.goalSelector.getAvailableGoals().stream().map(WrappedGoal::getGoal)
                .filter(NpcPatrolGoal.class::isInstance).map(NpcPatrolGoal.class::cast).findFirst().orElseThrow();
    }

    private static Consumer<NpcDefinition> patrol(GameTestHelper helper, WaypointPath.PatrolMode mode, BlockPos... points) {
        return definition -> {
            definition.getAi().setMovementType(NpcAi.MovementType.PATHING);
            definition.getAi().setWaypointPath(path(helper, mode, 0, points));
        };
    }

    private static WaypointPath path(GameTestHelper helper, WaypointPath.PatrolMode mode, int wait, BlockPos... points) {
        List<Waypoint> all = new ArrayList<>();
        for (BlockPos point : points) {
            Vec3 pos = Vec3.atBottomCenterOf(at(helper, point));
            all.add(new Waypoint(pos.x, pos.y, pos.z, wait));
        }
        return new WaypointPath(mode, all);
    }

    /** An empty stone floor as large as the chunk. */
    private static ServerPlayer ground(GameTestHelper helper) {
        helper.getLevel().getEntitiesOfClass(StoryNpcEntity.class, new AABB(at(helper, new BlockPos(8, 1, 8))).inflate(16))
                .forEach(StoryNpcEntity::discard);
        BlockPos.betweenClosed(new BlockPos(0, 0, 0), new BlockPos(15, 6, 15)).forEach(pos ->
                set(helper, pos, pos.getY() == 0 ? Blocks.STONE : Blocks.AIR));
        return onlooker(helper);
    }

    private static String where(GameTestHelper helper, StoryNpcEntity npc) {
        return npc.position().subtract(Vec3.atLowerCornerOf(at(helper, BlockPos.ZERO))) + ", path "
                + npc.getNavigation().getPath() + ", ticked " + npc.tickCount + " times";
    }

    private static StoryNpcEntity npc(GameTestHelper helper, String name, BlockPos pos, Consumer<NpcDefinition> setup) {
        NamespacedId id = NamespacedId.of("storynpcs:test/patrol_" + name);
        NpcDefinition definition = new NpcDefinition(id, name);
        definition.getAi().setWatchClosest(false);
        setup.accept(definition);
        StoryNpcEntity npc = helper.spawn(StoryNpcRegistry.STORY_NPC.get(), BlockPos.ZERO);
        Vec3 start = Vec3.atBottomCenterOf(at(helper, pos));
        npc.moveTo(start.x, start.y, start.z);
        var service = StoryNpcsAccess.mod(npc).getApplicationService();
        // The test world is kept between runs; start from a clean definition.
        service.deleteNpc(id);
        service.createNpc(definition);
        npc.setDefinitionId(id.toString());
        return npc;
    }
}
