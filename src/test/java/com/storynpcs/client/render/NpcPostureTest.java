package com.storynpcs.client.render;

import com.storynpcs.domain.npc.NpcAi.AnimationStance;
import com.storynpcs.domain.npc.NpcEmote;
import net.minecraft.client.model.HumanoidModel.ArmPose;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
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

    private void assertPlainPosture() {
        assertEquals(ArmPose.EMPTY, model.leftArmPose);
        assertEquals(ArmPose.EMPTY, model.rightArmPose);
        assertFalse(model.crouching);
    }

    @ParameterizedTest
    @EnumSource(AnimationStance.class)
    void aStanceStaysWithItsOwnNpc(AnimationStance stance) {
        model.setPosture(stance, NpcEmote.NONE, false);
        model.setPosture(AnimationStance.NORMAL, NpcEmote.NONE, false);
        assertPlainPosture();
    }

    @ParameterizedTest
    @EnumSource(NpcEmote.class)
    void anEmoteStaysWithItsOwnNpc(NpcEmote emote) {
        model.setPosture(AnimationStance.NORMAL, emote, false);
        model.applyEmote(emote, 0.5f, 10f);
        assertEquals(ArmPose.EMPTY, model.leftArmPose);
        assertEquals(ArmPose.EMPTY, model.rightArmPose);

        model.setPosture(AnimationStance.NORMAL, NpcEmote.NONE, false);
        assertPlainPosture();
    }

    @Test
    void stancesStillPoseTheirOwnNpc() {
        model.setPosture(AnimationStance.DANCING, NpcEmote.NONE, false);
        assertEquals(ArmPose.THROW_SPEAR, model.leftArmPose);
        assertEquals(ArmPose.THROW_SPEAR, model.rightArmPose);
        model.setPosture(AnimationStance.AIMING, NpcEmote.NONE, false);
        assertEquals(ArmPose.BOW_AND_ARROW, model.leftArmPose);
        assertEquals(ArmPose.BOW_AND_ARROW, model.rightArmPose);
        model.setPosture(AnimationStance.SNEAKING, NpcEmote.NONE, false);
        assertTrue(model.crouching);
        model.setPosture(AnimationStance.NORMAL, NpcEmote.CRAWL, false);
        assertTrue(model.crouching);
    }

    @Test
    void aimRaisesBothArmsOfItsOwnNpcAndTheSleevesFollow() {
        model.applyEmote(NpcEmote.AIM, 0.5f, 10f);
        assertEquals(-Math.PI / 2, model.rightArm.xRot, 1e-5);
        assertEquals(-Math.PI / 2, model.leftArm.xRot, 1e-5);
        assertEquals(model.rightArm.xRot, model.rightSleeve.xRot);
        assertEquals(model.leftArm.yRot, model.leftSleeve.yRot);
    }
}
