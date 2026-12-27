package com.storynpcs.lite.entity;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcAi.AnimationStance;
import com.storynpcs.domain.npc.NpcEmote;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRotateHeadPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData.DataValue;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemUseAnimation;

import java.util.List;

/**
 * Shows the mod's emotes and ready animations with what a client without it can move: the arms
 * swing, the head turns, the body crouches or lies flat. The NPC itself does not change.
 */
final class Gestures {
    /** SIT is up to the windows: somebody who sits needs a seat, which each client gets by itself. */
    enum Gesture { NONE, WAVE, CHEER, CLAP, HAMMER, STIR, POINT, AIM, NOD, SHAKE_HEAD, BOW, CRAWL, LIE, SIT, DANCE, RAISE, GUARD }

    private static final String SIT = "sit_on_ground";
    private static final int POSE = 6;
    private static final int BEAT_TICKS = 5;
    private static final int BLOW_TICKS = 6;
    private static final int AGAIN_TICKS = 40;

    private final StoryNpcEntity npc;
    private final Arm arm;
    private Gesture shown = Gesture.NONE;
    private Pose pose;
    private int age;
    private int blow;

    Gestures(StoryNpcEntity npc) {
        this.npc = npc;
        arm = new Arm(npc);
    }

    /** A blow or a movement of work. Minecraft swings the arms of players and monsters, but not of a mannequin. */
    void strike() { blow = BLOW_TICKS; }

    void tick() {
        Gesture now = wanted();
        if (now != shown) {
            if (shown != Gesture.NONE) rest();
            shown = now;
            age = 0;
        }
        if (blow > 0) {
            blow--;
            arm.hold(blow >= BLOW_TICKS / 2 ? ItemUseAnimation.TRIDENT : blow > 0 ? ItemUseAnimation.BLOCK : null);
        }
        if (now == Gesture.NONE) return;
        float wave = Mth.sin(age * 0.35F);
        boolean up = age / BEAT_TICKS % 2 == 0;
        switch (now) {
            case WAVE -> arm.hold(up ? ItemUseAnimation.TRIDENT : ItemUseAnimation.SPYGLASS);
            case CHEER -> arm.hold(up ? ItemUseAnimation.TRIDENT : null);
            case CLAP -> arm.hold(up ? ItemUseAnimation.BOW : null);
            case HAMMER -> arm.hold(up ? ItemUseAnimation.TRIDENT : ItemUseAnimation.BLOCK);
            case STIR -> arm.hold(up ? ItemUseAnimation.BRUSH : ItemUseAnimation.BLOCK);
            case POINT -> arm.hold(ItemUseAnimation.TOOT_HORN);
            case AIM -> arm.hold(ItemUseAnimation.BOW);
            case RAISE -> arm.hold(ItemUseAnimation.TRIDENT);
            case GUARD -> arm.hold(ItemUseAnimation.BLOCK);
            case NOD -> look(0, wave * 25);
            case SHAKE_HEAD -> look(wave * 32, npc.getXRot());
            case BOW -> {
                pose(Pose.CROUCHING);
                look(0, 40);
            }
            case CRAWL -> pose(Pose.SWIMMING);
            case LIE -> pose(Pose.SLEEPING);
            case DANCE -> {
                pose(up ? Pose.CROUCHING : Pose.STANDING);
                look(up ? 25 : -25, 0);
                arm.hold(up ? ItemUseAnimation.TRIDENT : null);
            }
            case NONE, SIT -> { }
        }
        // For whoever came near since.
        if (++age % AGAIN_TICKS == 0) {
            arm.again();
            if (pose != null) send(posed());
        }
    }

    private Gesture wanted() {
        if (!npc.isAlive()) return Gesture.NONE;
        if (npc.activeEmote() != NpcEmote.NONE) return like(npc.activeEmote());
        NamespacedId played = npc.playedAnimation();
        if (played != null) return like(played.getPath());
        return npc.animationStance() == AnimationStance.DANCING ? Gesture.DANCE : Gesture.NONE;
    }

    static Gesture like(NpcEmote emote) {
        return switch (emote) {
            case WAVE -> Gesture.WAVE;
            case POINT -> Gesture.POINT;
            case HUG, AIM -> Gesture.AIM;
            case YES -> Gesture.NOD;
            case NO -> Gesture.SHAKE_HEAD;
            case BOW -> Gesture.BOW;
            case CRAWL -> Gesture.CRAWL;
            case DANCE -> Gesture.DANCE;
            case NONE -> Gesture.NONE;
        };
    }

    /** What comes nearest to one of the mod's ready animations. */
    static Gesture like(String animation) {
        return switch (animation) {
            case "wave" -> Gesture.WAVE;
            case "cheer", "roar" -> Gesture.CHEER;
            case "clap" -> Gesture.CLAP;
            case "hammer", "slam" -> Gesture.HAMMER;
            case "sweep", "stir" -> Gesture.STIR;
            case "point", "drink", "charge" -> Gesture.POINT;
            case "hug", "aim" -> Gesture.AIM;
            case "yes" -> Gesture.NOD;
            case "no", "look_around" -> Gesture.SHAKE_HEAD;
            case "bow", "charge_ready" -> Gesture.BOW;
            case "slam_ready", "roar_ready", "call_down" -> Gesture.RAISE;
            case "guard_up" -> Gesture.GUARD;
            case "crawl" -> Gesture.CRAWL;
            case "lie_down" -> Gesture.LIE;
            case SIT -> Gesture.SIT;
            case "dance" -> Gesture.DANCE;
            default -> Gesture.NONE;
        };
    }

    boolean sits() { return shown == Gesture.SIT || shown == Gesture.NONE && npc.animationStance() == AnimationStance.SITTING; }

    private void rest() {
        pose(npc.getPose());
        pose = null;
        send(new ClientboundRotateHeadPacket(npc, Mth.packDegrees(npc.getYHeadRot())));
        turn(npc.getXRot());
        arm.hold(null);
    }

    private void pose(Pose wanted) {
        if (wanted == pose) return;
        pose = wanted;
        send(posed());
    }

    private Packet<ClientGamePacketListener> posed() {
        return new ClientboundSetEntityDataPacket(npc.getId(), List.of(new DataValue<>(POSE, EntityDataSerializers.POSE, pose)));
    }

    /** @param side degrees away from where it looks, to the right */
    private void look(float side, float down) {
        if (side != 0) send(new ClientboundRotateHeadPacket(npc, Mth.packDegrees(npc.getYHeadRot() + side)));
        turn(down);
    }

    private void turn(float down) {
        send(new ClientboundMoveEntityPacket.Rot(npc.getId(), Mth.packDegrees(npc.getYRot()), Mth.packDegrees(down), npc.onGround()));
    }

    private void send(Packet<ClientGamePacketListener> packet) { Viewers.send(npc, packet); }
}
