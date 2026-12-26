package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.animation.AnimationMoment;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.job.JobConfig;
import com.storynpcs.domain.job.JobType;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.function.Consumer;

/**
 * When an NPC starts and stops an animation; how that looks is up to the client. In a batch of
 * their own, because more tests in the shared one move the others next to different neighbours.
 */
@GameTestHolder(StoryNpcs.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AnimationGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";
    private static final NamespacedId BOW = NamespacedId.of("storynpcs:bow");
    private static final NamespacedId DANCE = NamespacedId.of("storynpcs:dance");

    private AnimationGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "animation")
    public static void anAnimationPlayedOnceEndsByItself(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "bows", def -> { });
        helper.assertTrue(npc.playAnimation(BOW), "bow comes with the mod");
        helper.assertTrue(BOW.equals(npc.playedAnimation()), "it plays at once");
        helper.succeedWhen(() -> helper.assertTrue(npc.playedAnimation() == null, "it should have ended"));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "animation")
    public static void aDanceGoesOnUntilItIsStopped(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "dances", def -> { });
        npc.playAnimation(DANCE);
        helper.assertFalse(npc.playAnimation(NamespacedId.of("storynpcs:no_such")), "an unknown one is refused");
        helper.runAfterDelay(120, () -> {
            helper.assertTrue(DANCE.equals(npc.playedAnimation()), "it still dances after several rounds");
            npc.stopAnimation();
            helper.assertTrue(npc.playedAnimation() == null, "and stops when told to");
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "animation")
    public static void aDanceForAWhileEndsInTime(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "dances_a_while", def -> { });
        npc.playAnimation(DANCE, 20);
        helper.runAfterDelay(10, () -> helper.assertTrue(DANCE.equals(npc.playedAnimation()), "it dances"));
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(npc.playedAnimation() == null, "20 ticks are over");
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "animation")
    public static void aBlowPlaysTheChosenAnimationButNeverCutsOneOff(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "strikes",
                def -> def.getDisplay().setAnimation(AnimationMoment.ATTACKING, BOW));
        npc.playMoment(AnimationMoment.WORKING);
        helper.assertTrue(npc.playedAnimation() == null, "nothing was chosen for work");
        npc.playMoment(AnimationMoment.ATTACKING);
        helper.assertTrue(BOW.equals(npc.playedAnimation()), "the chosen one plays");
        npc.playAnimation(DANCE);
        npc.playMoment(AnimationMoment.ATTACKING);
        helper.assertTrue(DANCE.equals(npc.playedAnimation()), "a blow does not replace what it was told to play");
        helper.succeed();
    }

    /** The puppet job keeps going round after round, without starting anew each time. */
    @GameTest(template = TEMPLATE, timeoutTicks = 300, batch = "animation")
    public static void aPuppetKeepsPlaying(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "puppet", def -> {
            JobConfig job = new JobConfig();
            job.setType(JobType.PUPPET);
            job.setScriptId(DANCE);
            job.setTickPeriod(20);
            def.setJob(job);
        });
        helper.onEachTick(() -> helper.assertTrue(helper.getTick() < 60 || DANCE.equals(npc.playedAnimation()),
                "the dance must not break off"));
        helper.runAfterDelay(200, helper::succeed);
    }

    private static StoryNpcEntity npc(GameTestHelper helper, String name, Consumer<NpcDefinition> setup) {
        NpcDefinition definition = new NpcDefinition(NamespacedId.of("storynpcs", "animation_test/" + name), name);
        setup.accept(definition);
        StoryNpcEntity npc = helper.spawn(StoryNpcRegistry.STORY_NPC.get(), new BlockPos(1, 1, 1));
        var service = StoryNpcsAccess.mod(npc).getApplicationService();
        // The test world is kept between runs; start from a clean definition.
        service.deleteNpc(definition.getId());
        service.createNpc(definition);
        npc.setDefinitionId(definition.getId().toString());
        return npc;
    }
}
