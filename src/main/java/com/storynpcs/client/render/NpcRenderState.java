package com.storynpcs.client.render;

import com.storynpcs.domain.animation.AnimationFrame;
import com.storynpcs.domain.npc.DisplayProjection;
import com.storynpcs.domain.npc.NpcAi.AnimationStance;
import com.storynpcs.domain.npc.NpcBodyLimb;
import com.storynpcs.domain.npc.NpcEmote;
import com.storynpcs.domain.npc.NpcLimbScale;
import net.minecraft.client.model.HumanoidModel.ArmPose;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * What one NPC looks like in one frame. Deliberately not an
 * {@code AvatarRenderState}: the game draws every state of that type with the
 * player renderer, whatever entity it came from.
 */
public class NpcRenderState extends HumanoidRenderState {

    @Nullable DisplayProjection projection;
    /** The mob this NPC looks like; null for a human body. */
    MobBodyRenderer.@Nullable Drawn mob;
    Identifier texture = StoryNpcRenderer.DEFAULT_TEXTURE;
    boolean slim;
    /** The player looking must not see this NPC at all, held items and name included. */
    boolean hidden;
    AnimationStance stance = AnimationStance.NORMAL;
    NpcEmote emote = NpcEmote.NONE;
    float emoteProgress;
    /** A boss that nothing hurts now. */
    boolean shielded;
    /** Sitting on the spot, not on a vehicle. */
    boolean sitsDown;
    @Nullable AnimationFrame animation;
    /** A figure on a screen that only does what {@link #animation} says. */
    boolean held;
    Map<NpcBodyLimb, NpcLimbScale> proportions = Map.of();

    @Nullable Component nameLine;
    @Nullable Component titleLine;
    @Nullable Component markLine;
    @Nullable Vec3 plateAnchor;

    /**
     * Sets the pose of this NPC from its resting stance and active emote. Every
     * field is written each time, because states are plain mutable objects.
     */
    void setPosture(AnimationStance stance, NpcEmote emote, boolean sneaking, boolean riding, ArmPose restingArms) {
        this.emote = emote;
        this.isPassenger = riding || stance == AnimationStance.SITTING;
        this.isCrouching = sneaking || stance == AnimationStance.SNEAKING || emote == NpcEmote.CRAWL;
        this.stance = stance;
        // The model poses the arms for the dancing and aiming stance itself.
        boolean stanceMovesArms = stance == AnimationStance.DANCING || stance == AnimationStance.AIMING;
        this.leftArmPose = this.rightArmPose = stanceMovesArms ? ArmPose.EMPTY : restingArms;
    }
}
