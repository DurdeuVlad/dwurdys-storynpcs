package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.creator.scene.SceneDefinition;
import com.storynpcs.creator.scene.SceneStep;
import com.storynpcs.creator.scene.SceneStep.Action;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcInventory.ItemSlot;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.runtime.orchestration.SceneRuntime.StartOutcome;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** NPCs that stand in the world play the steps of a scene. */
@GameTestHolder(StoryNpcs.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SceneGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";
    private static final NamespacedId ACTOR = NamespacedId.of("gametest:scene_actor");
    private static final NamespacedId FRIEND = NamespacedId.of("gametest:scene_friend");

    private SceneGameTests() {}

    private static StoryNpcEntity npc(GameTestHelper helper, NamespacedId id, int x, int z) {
        StoryNpcsAccess.mod(helper.getLevel()).getRegistry().registerNpc(new NpcDefinition(id, id.getPath()));
        StoryNpcEntity npc = helper.spawn(StoryNpcRegistry.STORY_NPC.get(), BlockPos.ZERO);
        npc.moveTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(at(helper, x, 1, z)));
        npc.setDefinitionId(id.toString());
        npc.setStartPosition(npc.blockPosition());
        return npc;
    }

    /** NPCs walk only in a chunk that is sure to run, and while somebody is near who could see it. */
    private static ServerPlayer stage(GameTestHelper helper) {
        var level = helper.getLevel();
        level.getEntitiesOfClass(StoryNpcEntity.class, new AABB(at(helper, 8, 2, 8)).inflate(12))
                .forEach(StoryNpcEntity::discard);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = 0; y < 8; y++) {
                    level.setBlock(at(helper, x, y, z), (y == 0 ? Blocks.STONE : Blocks.AIR).defaultBlockState(), 18);
                }
            }
        }
        ServerPlayer player = MockPlayers.join(helper);
        player.moveTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(at(helper, 14, 1, 14)));
        return player;
    }

    private static BlockPos at(GameTestHelper helper, int x, int y, int z) {
        BlockPos test = helper.absolutePos(BlockPos.ZERO);
        return new BlockPos(test.getX() & ~15, test.getY(), test.getZ() & ~15).offset(x, y, z);
    }

    private static SceneStep step(double at, NamespacedId npc, Action action, String value) {
        return new SceneStep(at, npc, action, value, null, null);
    }

    private static SceneDefinition scene(String name, SceneStep... steps) {
        SceneDefinition scene = new SceneDefinition();
        scene.setId(NamespacedId.of("gametest:" + name));
        scene.setSteps(List.of(steps));
        return scene;
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400, batch = "scene_steps")
    public static void npcPlaysItsPartAndGoesBack(GameTestHelper helper) {
        ServerPlayer player = stage(helper);
        var level = helper.getLevel();
        var runtime = StoryNpcsAccess.mod(level).getSceneRuntime();
        StoryNpcEntity actor = npc(helper, ACTOR, 2, 2);
        StoryNpcEntity friend = npc(helper, FRIEND, 2, 9);
        var home = actor.position();
        BlockPos goal = at(helper, 8, 1, 2);
        SceneDefinition scene = scene("part",
                step(1, ACTOR, Action.WALK, goal.getX() + " " + goal.getY() + " " + goal.getZ()),
                step(0, ACTOR, Action.SIZE, "8"),
                step(0, ACTOR, Action.FACTION, "gametest:guards"),
                new SceneStep(0, ACTOR, Action.EQUIP, "minecraft:bread", ItemSlot.RIGHT_HAND, null),
                step(0, FRIEND, Action.POSE, "SITTING"),
                step(0, FRIEND, Action.LOOK, ACTOR.toString()),
                step(0, FRIEND, Action.COMMAND, "tag @s add scene_command"));
        helper.assertFalse(scene.validate().hasErrors(), scene.validate().toString());
        Checks.assertValueEqual(helper, runtime.start(scene, level, goal, level.getGameTime()).outcome(),
                StartOutcome.STARTED, "start");
        helper.assertTrue(actor.getMainHandItem().is(Items.BREAD), "bread in the hand at once");
        Checks.assertValueEqual(helper, actor.getDefinition().orElseThrow().getDisplay().getModelSize(), 8, "size");
        Checks.assertValueEqual(helper, friend.animationStance(), NpcAi.AnimationStance.SITTING, "the friend sits");
        helper.assertTrue(friend.getTags().contains("scene_command"), "its command ran as the NPC");
        helper.assertTrue(Math.abs(net.minecraft.util.Mth.degreesDifference(friend.getYRot(), 180)) < 1,
                "the friend looks at the actor, yaw " + friend.getYRot());
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(actor.position().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(goal)) < 1,
                        "the actor walks to its goal"))
                .thenWaitUntil(() -> helper.assertFalse(runtime.isRunning(scene.getId()), "the scene ends"))
                .thenExecute(() -> {
                    Checks.assertValueEqual(helper, actor.getStartPosition(), goal, "it now belongs there");
                    CompoundTag saved = new CompoundTag();
                    actor.addAdditionalSaveData(saved);
                    StoryNpcEntity loaded = StoryNpcRegistry.STORY_NPC.get().create(level);
                    loaded.readAdditionalSaveData(saved);
                    helper.assertTrue(loaded.getMainHandItem().is(Items.BREAD)
                                    && loaded.getDefinition().orElseThrow().getDisplay().getModelSize() == 8,
                            "the change lasts over a restart");
                    Checks.assertValueEqual(helper, runtime.reset(scene, level.getServer()), 2, "NPCs that change back");
                    helper.assertTrue(actor.position().distanceTo(home) < 0.5, "back in its old place");
                    helper.assertTrue(actor.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty(), "empty hand");
                    Checks.assertValueEqual(helper, friend.animationStance(), NpcAi.AnimationStance.NORMAL, "stands again");
                    actor.discard();
                    friend.discard();
                    player.getServer().getPlayerList().remove(player);
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400, batch = "scene_follow")
    public static void npcFollowsUntilItIsToldToStop(GameTestHelper helper) {
        ServerPlayer player = stage(helper);
        var level = helper.getLevel();
        var runtime = StoryNpcsAccess.mod(level).getSceneRuntime();
        StoryNpcEntity actor = npc(helper, ACTOR, 2, 2);
        StoryNpcEntity leader = npc(helper, FRIEND, 10, 10);
        SceneDefinition scene = scene("follow", step(0, ACTOR, Action.FOLLOW, FRIEND.toString()),
                step(6, ACTOR, Action.FOLLOW, "none"));
        runtime.start(scene, level, actor.blockPosition(), level.getGameTime());
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(actor.distanceTo(leader) < 4, "it comes to its leader"))
                .thenWaitUntil(() -> helper.assertFalse(runtime.isRunning(scene.getId()), "the scene ends"))
                .thenExecute(() -> {
                    Checks.assertValueEqual(helper, runtime.start(scene("nobody", step(0, NamespacedId.of("gametest:nobody"),
                                    Action.SAY, "Hi")), level, actor.blockPosition(), level.getGameTime()).outcome(),
                            StartOutcome.NOBODY_THERE, "a scene without its actors");
                    actor.discard();
                    leader.discard();
                    player.getServer().getPlayerList().remove(player);
                })
                .thenSucceed();
    }

    // ---- the camera ----

    /** A scene is about whoever started it, also when somebody else stands closer to the NPC. */
    @GameTest(template = TEMPLATE, batch = "scene_guest")
    public static void theStarterIsThePlayerOfAScene(GameTestHelper helper) {
        ServerPlayer starter = stage(helper), closer = MockPlayers.join(helper);
        StoryNpcEntity npc = npc(helper, ACTOR, 2, 2);
        closer.moveTo(Vec3.atBottomCenterOf(at(helper, 3, 1, 2)));
        var level = helper.getLevel();
        var runtime = StoryNpcsAccess.mod(level).getSceneRuntime();
        helper.runAfterDelay(2, () -> {
            runtime.start(scene("guest", step(0, ACTOR, Action.LOOK, "player")), level, at(helper, 8, 1, 8),
                    level.getGameTime(), starter, null);
            helper.assertTrue(Math.abs(net.minecraft.util.Mth.wrapDegrees(npc.getYRot() + 45)) < 10, "looks to the starter, not to " + npc.getYRot());
            // A command of the scene finds them wherever they are.
            level.getServer().getPlayerList().remove(closer);
            starter.moveTo(Vec3.atBottomCenterOf(at(helper, 150, 1, 8)));
            runtime.start(scene("guest_far", step(0, ACTOR, Action.COMMAND, "tag %player% add scene_far")), level, at(helper, 8, 1, 8),
                    level.getGameTime(), starter, null);
            helper.assertTrue(starter.getTags().contains("scene_far"), "the command is for the starter, however far away");
            npc.discard();
            level.getServer().getPlayerList().remove(starter);
            helper.succeed();
        });
    }

    private static SceneDefinition film(String name, com.storynpcs.creator.scene.SceneCamera.Watchers watchers, BlockPos at) {
        SceneDefinition scene = scene(name);
        scene.getCamera().setWatchers(watchers);
        scene.getCamera().setRadius(20);
        scene.getCamera().setSeconds(2);
        scene.getCamera().setShots(List.of(new com.storynpcs.creator.scene.CameraShot(0, at.getX(), at.getY() + 5, at.getZ(), 0, 40,
                "player", com.storynpcs.creator.scene.CameraShot.Move.CUT, "Long ago")));
        return scene;
    }

    /** Whoever sees a cutscene is safe until it ends, and only those see it whom the scene names. */
    @GameTest(template = TEMPLATE, timeoutTicks = 400, batch = "scene_camera")
    public static void cutscenesHaveTheRightPlayersAndKeepThemSafe(GameTestHelper helper) {
        ServerPlayer near = stage(helper), starter = MockPlayers.join(helper), away = MockPlayers.join(helper);
        near.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        starter.moveTo(Vec3.atBottomCenterOf(at(helper, 12, 1, 14)));
        away.moveTo(Vec3.atBottomCenterOf(at(helper, 100, 1, 14)));
        var level = helper.getLevel();
        var runtime = StoryNpcsAccess.mod(level).getSceneRuntime();
        var cutscenes = runtime.cutscenes();
        BlockPos middle = at(helper, 8, 1, 8);
        SceneDefinition all = film("film_near", com.storynpcs.creator.scene.SceneCamera.Watchers.NEAR, middle);
        SceneDefinition one = film("film_starter", com.storynpcs.creator.scene.SceneCamera.Watchers.STARTER, middle);
        one.getCamera().setSkippable(false);
        helper.assertFalse(all.validate().hasErrors(), all.validate().toString());
        helper.startSequence()
                .thenIdle(65) // players cannot be hurt right after they join
                .thenExecute(() -> {
                    Checks.assertValueEqual(helper, runtime.start(all, level, middle, level.getGameTime(), starter, null).outcome(),
                            StartOutcome.STARTED, "a scene that is only a camera");
                    helper.assertTrue(cutscenes.isWatching(near) && cutscenes.isWatching(starter), "everybody near sees it");
                    helper.assertFalse(cutscenes.isWatching(away), "whoever is far away does not");
                    float health = near.getHealth();
                    near.hurt(level.damageSources().magic(), 3);
                    helper.assertTrue(near.getHealth() == health, "nothing hurts them");
                    var zombie = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
                    zombie.moveTo(Vec3.atBottomCenterOf(middle));
                    zombie.setTarget(near);
                    helper.assertTrue(zombie.getTarget() == null, "and nobody goes after them");
                    cutscenes.skip(near, false);
                    helper.assertFalse(cutscenes.isWatching(near), "one of them has seen enough");
                    helper.assertTrue(cutscenes.isWatching(starter) && runtime.isRunning(all.getId()), "it goes on for the other");
                    near.hurt(level.damageSources().magic(), 3);
                    helper.assertTrue(near.getHealth() < health, "who does not look can be hurt again");
                    zombie.setTarget(near);
                    helper.assertTrue(zombie.getTarget() == near, "and hunted");
                    zombie.discard();
                })
                .thenWaitUntil(() -> helper.assertFalse(runtime.isRunning(all.getId()), "it ends with its camera"))
                .thenWaitUntil(() -> helper.assertFalse(cutscenes.isWatching(starter), "and lets everybody go"))
                .thenExecute(() -> {
                    runtime.start(one, level, middle, level.getGameTime(), starter, null);
                    helper.assertTrue(cutscenes.isWatching(starter) && !cutscenes.isWatching(near), "only the starter sees this one");
                    cutscenes.skip(starter, false);
                    helper.assertTrue(cutscenes.isWatching(starter), "which cannot be skipped");
                    runtime.start(one, level, middle, level.getGameTime(), near, List.of(near));
                    helper.assertTrue(cutscenes.isWatching(near), "a second player comes in while it plays");
                    cutscenes.skip(near, true);
                    helper.assertFalse(cutscenes.isWatching(near), "a game without cutscenes never holds its player");
                    runtime.cancel(one.getId(), "test");
                    helper.assertFalse(cutscenes.isWatching(starter), "a stopped scene lets go at once");
                    for (ServerPlayer player : List.of(near, starter, away)) level.getServer().getPlayerList().remove(player);
                })
                .thenSucceed();
    }

    /** A party does the same step of a story at the same time: each of them gets what the scene does for its player. */
    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "scene_party")
    public static void everybodyForWhomAScenePlaysGetsItsCommands(GameTestHelper helper) {
        ServerPlayer first = stage(helper), second = RegionGameTests.player(helper, "Second"), third = RegionGameTests.player(helper, "Third");
        StoryNpcEntity npc = npc(helper, ACTOR, 2, 2);
        var level = helper.getLevel();
        var runtime = StoryNpcsAccess.mod(level).getSceneRuntime();
        BlockPos middle = at(helper, 8, 1, 8);
        SceneDefinition scene = scene("each", step(0, ACTOR, Action.COMMAND, "tag %player% add scene_early"),
                step(1.5, ACTOR, Action.COMMAND, "tag %player% add scene_late"));
        helper.startSequence()
                .thenIdle(2)
                .thenExecute(() -> runtime.start(scene, level, middle, level.getGameTime(), null, List.of(first)))
                .thenIdle(10)
                .thenExecute(() -> {
                    runtime.start(scene, level, middle, level.getGameTime(), null, List.of(second));
                    runtime.start(scene, level, middle, level.getGameTime(), null, List.of(third));
                    helper.assertTrue(second.getTags().contains("scene_early"), "whoever comes later gets what has already happened");
                    helper.assertFalse(first.getTags().contains("scene_late") || second.getTags().contains("scene_late"), "the rest comes at its time");
                    level.getServer().getPlayerList().remove(third);
                    helper.assertTrue(third.getTags().contains("scene_late"), "whoever leaves gets the rest at once");
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    helper.assertTrue(first.getTags().contains("scene_late") && second.getTags().contains("scene_late"), "both get the rest");
                    npc.discard();
                    for (ServerPlayer player : List.of(first, second)) level.getServer().getPlayerList().remove(player);
                })
                .thenSucceed();
    }

    /** Where nobody but the camera moves, a player who comes later misses nothing. */
    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "scene_late")
    public static void whoeverComesLaterSeesAStillSceneFromTheStart(GameTestHelper helper) {
        ServerPlayer first = stage(helper), second = MockPlayers.join(helper);
        var level = helper.getLevel();
        var runtime = StoryNpcsAccess.mod(level).getSceneRuntime();
        var cutscenes = runtime.cutscenes();
        BlockPos middle = at(helper, 8, 1, 8);
        SceneDefinition scene = film("late", com.storynpcs.creator.scene.SceneCamera.Watchers.STARTER, middle);
        helper.startSequence()
                .thenIdle(2)
                .thenExecute(() -> runtime.start(scene, level, middle, level.getGameTime(), null, List.of(first)))
                .thenIdle(30)
                .thenExecute(() -> runtime.start(scene, level, middle, level.getGameTime(), null, List.of(second)))
                .thenIdle(38)
                .thenExecute(() -> {
                    helper.assertFalse(cutscenes.isWatching(first), "the first one has seen it all");
                    helper.assertTrue(cutscenes.isWatching(second), "the second one still looks");
                    for (ServerPlayer player : List.of(first, second)) level.getServer().getPlayerList().remove(player);
                })
                .thenSucceed();
    }
}
