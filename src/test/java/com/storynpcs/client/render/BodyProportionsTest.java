package com.storynpcs.client.render;

import com.storynpcs.domain.npc.NpcAi.AnimationStance;
import com.storynpcs.domain.npc.NpcBodyLimb;
import com.storynpcs.domain.npc.NpcEmote;
import com.storynpcs.domain.npc.NpcLimbScale;
import com.storynpcs.client.render.StoryNpcRenderer.StoryNpcPlayerModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BodyProportionsTest {

    private final StoryNpcPlayerModel model = new StoryNpcPlayerModel(LayerDefinition.create(
            PlayerModel.createMesh(CubeDeformation.NONE, false), 64, 64).bakeRoot(), false);

    /** Where a point of a part ends up, for a part that is not turned. */
    private static float y(ModelPart part, float inside) { return part.y + inside * part.yScale; }

    @Test
    @DisplayName("Feet stay on the ground, the body on the legs, and head and arms on the body")
    void partsStayTogether() {
        for (float legs : new float[] {0.3f, 1, 2.5f}) {
            for (float body : new float[] {0.5f, 1, 2}) {
                BodyProportions.reset(model);
                // What vanilla sets for every entity before the pose.
                model.rightArm.x = -5;
                model.leftArm.x = 5;
                model.head.y = model.body.y = 0;
                model.rightArm.y = model.leftArm.y = 2;
                model.rightLeg.y = model.leftLeg.y = 12;
                BodyProportions.apply(model, Map.of(NpcBodyLimb.LEGS, new NpcLimbScale(1, legs, 1),
                        NpcBodyLimb.BODY, new NpcLimbScale(1.5f, body, 1), NpcBodyLimb.HEAD, new NpcLimbScale(2, 2, 2)));
                assertEquals(24, y(model.leftLeg, 12), 1e-4);
                assertEquals(model.leftLeg.y, y(model.body, 12), 1e-4);
                assertEquals(model.body.y, model.head.y, 1e-4);
                // The inner side of the arm touches the side of the body.
                assertEquals(4 * 1.5f, model.leftArm.x - 1, 1e-4);
                assertEquals(-4 * 1.5f, model.rightArm.x + 1, 1e-4);
            }
        }
    }

    @Test
    @DisplayName("The next NPC gets a normal body back")
    void nothingCarriesOver() {
        BodyProportions.apply(model, Map.of(NpcBodyLimb.BODY, new NpcLimbScale(2, 2, 2)));
        BodyProportions.reset(model);
        model.setPosture(AnimationStance.NORMAL, NpcEmote.NONE, false);
        assertEquals(1, model.body.yScale);
        assertEquals(1.9f, model.leftLeg.x);
    }
}
