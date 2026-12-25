package com.storynpcs.client.render;

import com.storynpcs.domain.npc.NpcAi.AnimationStance;
import com.storynpcs.domain.npc.NpcEmote;
import net.minecraft.client.model.HumanoidModel.ArmPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.player.PlayerModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("One shared model: no NPC takes over the pose of the NPC drawn before it")
class NpcPostureTest {

    private final StoryNpcRenderer.StoryNpcPlayerModel model = new StoryNpcRenderer.StoryNpcPlayerModel(
            LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, false), 64, 64).bakeRoot(), false);

    private static NpcRenderState state(AnimationStance stance, NpcEmote emote) {
        return pose(new NpcRenderState(), stance, emote);
    }

    private static NpcRenderState pose(NpcRenderState state, AnimationStance stance, NpcEmote emote) {
        state.setPosture(stance, emote, false, false, ArmPose.EMPTY);
        state.emoteProgress = 0.5f;
        state.ageInTicks = 10f;
        return state;
    }

    /** Where every limb ends up, to compare two NPCs. */
    private float[] drawn(NpcRenderState state) {
        model.setupAnim(state);
        var parts = java.util.List.of(model.head, model.body, model.leftArm, model.rightArm, model.leftLeg, model.rightLeg);
        float[] all = new float[parts.size() * 6];
        for (int i = 0; i < parts.size(); i++) {
            var p = parts.get(i);
            System.arraycopy(new float[] {p.x, p.y, p.z, p.xRot, p.yRot, p.zRot}, 0, all, i * 6, 6);
        }
        return all;
    }

    @ParameterizedTest
    @EnumSource(AnimationStance.class)
    void aStanceStaysWithItsOwnNpc(AnimationStance stance) {
        float[] plain = drawn(state(AnimationStance.NORMAL, NpcEmote.NONE));
        drawn(state(stance, NpcEmote.NONE));
        assertEquals(java.util.Arrays.toString(plain),
                java.util.Arrays.toString(drawn(state(AnimationStance.NORMAL, NpcEmote.NONE))));
    }

    @ParameterizedTest
    @EnumSource(NpcEmote.class)
    void anEmoteStaysWithItsOwnNpc(NpcEmote emote) {
        float[] plain = drawn(state(AnimationStance.NORMAL, NpcEmote.NONE));
        drawn(state(AnimationStance.NORMAL, emote));
        assertEquals(java.util.Arrays.toString(plain),
                java.util.Arrays.toString(drawn(state(AnimationStance.NORMAL, NpcEmote.NONE))));
    }

    @Test
    void aReusedStateForgetsTheEarlierPosture() {
        NpcRenderState state = state(AnimationStance.DANCING, NpcEmote.CRAWL);
        pose(state, AnimationStance.NORMAL, NpcEmote.NONE);
        assertEquals(ArmPose.EMPTY, state.leftArmPose);
        assertEquals(ArmPose.EMPTY, state.rightArmPose);
        assertFalse(state.isCrouching);
        assertFalse(state.isPassenger);
    }

    @Test
    void stancesStillPoseTheirOwnNpc() {
        assertTrue(state(AnimationStance.SNEAKING, NpcEmote.NONE).isCrouching);
        assertTrue(state(AnimationStance.NORMAL, NpcEmote.CRAWL).isCrouching);
        assertTrue(state(AnimationStance.SITTING, NpcEmote.NONE).isPassenger);
    }

    @ParameterizedTest
    @EnumSource(net.minecraft.world.entity.HumanoidArm.class)
    void danceAndAimStancesRaiseBothArms(net.minecraft.world.entity.HumanoidArm mainArm) {
        NpcRenderState dancing = state(AnimationStance.DANCING, NpcEmote.NONE);
        dancing.mainArm = mainArm;
        model.setupAnim(dancing);
        assertEquals(-Math.PI, model.rightArm.xRot, 0.1);
        assertEquals(-Math.PI, model.leftArm.xRot, 0.1);

        NpcRenderState aiming = state(AnimationStance.AIMING, NpcEmote.NONE);
        aiming.mainArm = mainArm;
        model.setupAnim(aiming);
        assertEquals(-Math.PI / 2, model.rightArm.xRot, 0.1);
        assertEquals(-Math.PI / 2, model.leftArm.xRot, 0.1);
        assertEquals(-0.5, model.rightArm.yRot, 1e-5);
        assertEquals(0.1, model.leftArm.yRot, 1e-5);
    }

    @Test
    void aimRaisesBothArmsOfItsOwnNpc() {
        model.setupAnim(state(AnimationStance.NORMAL, NpcEmote.AIM));
        assertEquals(-Math.PI / 2, model.rightArm.xRot, 1e-5);
        assertEquals(-Math.PI / 2, model.leftArm.xRot, 1e-5);
    }
}
