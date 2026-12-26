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
}
