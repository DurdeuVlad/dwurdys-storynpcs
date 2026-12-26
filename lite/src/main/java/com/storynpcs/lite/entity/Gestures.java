package com.storynpcs.lite.entity;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcAi.AnimationStance;
import com.storynpcs.domain.npc.NpcEmote;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRotateHeadPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData.DataValue;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;

import java.util.List;

/**
 * Shows the mod's emotes and ready animations with what a client without it can move: the arms
 * swing, the head turns, the body crouches or lies flat. The NPC itself does not change.
 */
final class Gestures {
    /** SIT is up to the windows: somebody who sits needs a seat, which each client gets by itself. */
    enum Gesture { NONE, SWING, POINT, HUG, NOD, SHAKE_HEAD, BOW, CRAWL, LIE, SIT, DANCE }

    private static final String SIT = "sit_on_ground";
    private static final int POSE = 6;
    private static final int SWING_TICKS = 7;
    private static final int BEAT_TICKS = 5;

    private final StoryNpcEntity npc;
    private Gesture shown = Gesture.NONE;
    private Pose pose;
    private int age;

    Gestures(StoryNpcEntity npc) { this.npc = npc; }

    void tick() {
        Gesture now = wanted();
        if (now != shown) {
            if (shown != Gesture.NONE) rest();
            shown = now;
            age = 0;
        }
        if (now == Gesture.NONE) return;
        float wave = Mth.sin(age * 0.35F);
        switch (now) {
            case SWING -> swing(SWING_TICKS, false);
            case POINT -> swing(2 * SWING_TICKS, false);
            case HUG -> swing(2 * SWING_TICKS, true);
            case NOD -> look(0, wave * 25);
            case SHAKE_HEAD -> look(wave * 32, npc.getXRot());
            case BOW -> {
                pose(Pose.CROUCHING);
                look(0, 40);
            }
            case CRAWL -> pose(Pose.SWIMMING);
            case LIE -> pose(Pose.SLEEPING);
            case DANCE -> {
                boolean down = age / BEAT_TICKS % 2 == 0;
                pose(down ? Pose.CROUCHING : Pose.STANDING);
                look(down ? 25 : -25, 0);
                swing(2 * BEAT_TICKS, true);
            }
            case NONE, SIT -> { }
        }
        age++;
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
            case WAVE -> Gesture.SWING;
            case POINT -> Gesture.POINT;
            case HUG -> Gesture.HUG;
            case YES -> Gesture.NOD;
            case NO -> Gesture.SHAKE_HEAD;
            case BOW -> Gesture.BOW;
            case CRAWL -> Gesture.CRAWL;
            case DANCE -> Gesture.DANCE;
            case NONE, AIM -> Gesture.NONE;
        };
    }

    /** What comes nearest to one of the mod's ready animations. */
    static Gesture like(String animation) {
        return switch (animation) {
            case "wave", "cheer", "clap", "hammer", "sweep", "stir" -> Gesture.SWING;
            case "point", "drink" -> Gesture.POINT;
            case "hug" -> Gesture.HUG;
            case "yes" -> Gesture.NOD;
            case "no", "look_around" -> Gesture.SHAKE_HEAD;
            case "bow" -> Gesture.BOW;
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
    }

    private void pose(Pose wanted) {
        if (wanted == pose) return;
        pose = wanted;
        send(new ClientboundSetEntityDataPacket(npc.getId(), List.of(new DataValue<>(POSE, EntityDataSerializers.POSE, wanted))));
    }

    /** @param side degrees away from where it looks, to the right */
    private void look(float side, float down) {
        if (side != 0) send(new ClientboundRotateHeadPacket(npc, Mth.packDegrees(npc.getYHeadRot() + side)));
        turn(down);
    }

    private void turn(float down) {
        send(new ClientboundMoveEntityPacket.Rot(npc.getId(), Mth.packDegrees(npc.getYRot()), Mth.packDegrees(down), npc.onGround()));
    }

    private void swing(int every, boolean both) {
        if (age % every == 0) send(new ClientboundAnimatePacket(npc, ClientboundAnimatePacket.SWING_MAIN_HAND));
        if (both && age % every == every / 2) send(new ClientboundAnimatePacket(npc, ClientboundAnimatePacket.SWING_OFF_HAND));
    }

    private void send(Packet<ClientGamePacketListener> packet) { Viewers.send(npc, packet); }
}
