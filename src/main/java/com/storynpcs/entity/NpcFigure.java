package com.storynpcs.entity;

import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.animation.AnimatedPart;
import com.storynpcs.domain.animation.AnimationFrame;
import com.storynpcs.domain.animation.AnimationLibrary;
import com.storynpcs.domain.animation.AnimationMoment;
import com.storynpcs.domain.animation.AnimationView;
import com.storynpcs.domain.animation.NpcAnimation;
import com.storynpcs.domain.animation.Playback;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcEmote;

import java.util.Map;

/**
 * Decides on the client which animation an NPC shows: one it was told to play,
 * else the one its author chose for what it is doing right now.
 */
public final class NpcFigure {

    /** How fast the legs swing when a walk begins, and when it has ended; apart, so that it does not flicker. */
    private static final float WALKS = 0.15f;
    private static final float STANDS = 0.05f;

    private final StoryNpcEntity npc;
    private final AnimationView view = new AnimationView();
    private AnimationFrame shown;
    private boolean walking;
    /** Told: the animation and its start, as sent by the server, and that start on the clock of this client. */
    private String toldKey;
    private double toldStart;
    private String momentKey;
    private double momentStart;

    NpcFigure(StoryNpcEntity npc) { this.npc = npc; }

    /** For a figure on a screen: holds it like this, whatever the NPC plays. Null lets it go. */
    public void hold(AnimationFrame frame) { this.shown = frame; }

    public boolean isHeld() { return shown != null; }

    /**
     * @param swing how far the legs swing
     * @param now   age of the NPC on this client, in ticks
     */
    public AnimationFrame at(float swing, float now) {
        if (shown != null) return shown;
        walking = swing > (walking ? STANDS : WALKS);
        AnimationView.Playing playing = playing(now);
        AnimationFrame frame = view.at(playing, now);
        // A blow must be seen, also from an NPC that stands with folded arms.
        float blow = npc.getAttackAnim(now - (float) Math.floor(now));
        if (playing != null && playing.key().equals(momentKey) && blow > 0) {
            float left = 1 - Math.min(1, (float) Math.sin(blow * Math.PI) * 2);
            frame.fade(AnimatedPart.RIGHT_ARM, left);
            frame.fade(AnimatedPart.LEFT_ARM, left);
            frame.fade(AnimatedPart.BODY, left);
        }
        return frame;
    }

    private AnimationView.Playing playing(float now) {
        var mod = StoryNpcsAccess.mod(npc);
        if (mod == null || npc.deathTime > 0 || npc.isSleeping()) return null;
        AnimationLibrary library = mod.getAnimationLibrary();
        NamespacedId toldId = npc.playedAnimation();
        NpcAnimation told = library.get(toldId);
        if (told != null) {
            String key = toldId + "@" + npc.animationStart();
            if (!key.equals(toldKey)) {
                toldKey = key;
                long passed = npc.level().getGameTime() - npc.animationStart();
                // The clocks differ by a tick or two; more than that means it began before we came near.
                toldStart = passed > 3 ? now - passed : now;
            }
            return new AnimationView.Playing(key, told, toldStart, npc.animationPlayback());
        }
        return npc.activeEmote() == NpcEmote.NONE ? moment(library, now) : null;
    }

    private AnimationView.Playing moment(AnimationLibrary library, float now) {
        var definition = npc.getRenderDefinition().orElse(null);
        if (definition == null || definition.getDisplay() == null) return null;
        Map<AnimationMoment, NamespacedId> chosen = definition.getDisplay().getAnimations();
        if (chosen.isEmpty()) return null;
        AnimationMoment moment = AnimationMoment.TALKING;
        NpcAnimation animation = npc.isTalking() ? library.get(chosen.get(moment)) : null;
        if (animation == null) {
            if (npc.isPassenger()) return null;
            moment = walking ? AnimationMoment.WALKING : AnimationMoment.STANDING;
            animation = library.get(chosen.get(moment));
        }
        if (animation == null) return null;
        String key = moment.wire() + ":" + animation.getId();
        if (!key.equals(momentKey)) {
            momentKey = key;
            // A crowd must not move like one: everybody is at another point of the round.
            momentStart = moment == AnimationMoment.TALKING ? now : now - npc.getId() * 37L % animation.length();
        }
        Playback playback = moment != AnimationMoment.TALKING && animation.getPlayback() == Playback.ONCE
                ? Playback.REPEAT : animation.getPlayback();
        return new AnimationView.Playing(key, animation, momentStart, playback);
    }
}
