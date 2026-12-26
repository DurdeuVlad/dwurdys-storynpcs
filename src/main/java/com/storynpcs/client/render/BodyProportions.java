package com.storynpcs.client.render;

import com.storynpcs.domain.npc.NpcBodyLimb;
import com.storynpcs.domain.npc.NpcLimbScale;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;

import java.util.Map;

/**
 * Gives head, body, arms and legs of a human model a size of their own. The joints move along: feet
 * stay on the ground, the body stands on the legs, and head and arms sit on the body. Lengths are in
 * pixels of the model, 16 to a block, and count downwards from the shoulders to the ground at 24.
 */
final class BodyProportions {

    private static final float GROUND = 24;
    private static final float LENGTH = 12;
    private static final float HALF_BODY = 4;
    private static final float SHOULDER = 2;

    private BodyProportions() {}

    /** Call after the pose is set: whatever a pose moved a joint by is kept, in the size of the body. */
    static void apply(HumanoidModel<?> model, Map<NpcBodyLimb, NpcLimbScale> sizes) {
        if (sizes.isEmpty()) return;
        NpcLimbScale head = sizes.getOrDefault(NpcBodyLimb.HEAD, NpcLimbScale.NORMAL);
        NpcLimbScale body = sizes.getOrDefault(NpcBodyLimb.BODY, NpcLimbScale.NORMAL);
        NpcLimbScale arms = sizes.getOrDefault(NpcBodyLimb.ARMS, NpcLimbScale.NORMAL);
        NpcLimbScale legs = sizes.getOrDefault(NpcBodyLimb.LEGS, NpcLimbScale.NORMAL);
        float hip = GROUND - LENGTH * legs.height();
        float neck = hip - LENGTH * body.height();
        // An arm's joint is one pixel away from the body, inside the arm.
        float armX = HALF_BODY * body.width() + arms.width();
        joint(model.head, 0, 0, 0, neck, body, head);
        joint(model.body, 0, 0, 0, neck, body, body);
        joint(model.rightArm, -5, SHOULDER, -armX, neck + SHOULDER * body.height(), body, arms);
        joint(model.leftArm, 5, SHOULDER, armX, neck + SHOULDER * body.height(), body, arms);
        joint(model.rightLeg, -1.9F, LENGTH, -1.9F * body.width(), hip, body, legs);
        joint(model.leftLeg, 1.9F, LENGTH, 1.9F * body.width(), hip, body, legs);
    }

    /** Back to one size for all; the model is shared, and the pose of the next NPC sets no scale. */
    static void reset(HumanoidModel<?> model) {
        for (ModelPart part : new ModelPart[] {model.head, model.body, model.rightArm, model.leftArm,
                model.rightLeg, model.leftLeg}) {
            part.xScale = part.yScale = part.zScale = 1;
        }
        model.rightLeg.x = -1.9F;
        model.leftLeg.x = 1.9F;
        model.head.x = model.head.z = model.body.x = model.body.z = 0;
    }

    private static void joint(ModelPart part, float usualX, float usualY, float x, float y,
                              NpcLimbScale body, NpcLimbScale own) {
        part.x = x + (part.x - usualX) * body.width();
        part.y = y + (part.y - usualY) * body.height();
        part.z *= body.height();
        part.xScale *= own.width();
        part.yScale *= own.height();
        part.zScale *= own.depth();
    }
}
