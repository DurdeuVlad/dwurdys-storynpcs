package com.storynpcs.domain.animation;

import com.storynpcs.domain.common.NamespacedId;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static com.storynpcs.domain.animation.AnimatedPart.BODY;
import static com.storynpcs.domain.animation.AnimatedPart.HEAD;
import static com.storynpcs.domain.animation.AnimatedPart.LEFT_ARM;
import static com.storynpcs.domain.animation.AnimatedPart.LEFT_LEG;
import static com.storynpcs.domain.animation.AnimatedPart.RIGHT_ARM;
import static com.storynpcs.domain.animation.AnimatedPart.RIGHT_LEG;
import static com.storynpcs.domain.animation.AnimatedPart.WHOLE;

/**
 * The animations that come with the mod. Any NPC can play them, and an author
 * can start an own animation from each. An own animation with the same id wins.
 */
public final class ReadyAnimations {

    private static final Map<NamespacedId, NpcAnimation> ALL = all();

    private ReadyAnimations() {}

    /** In the order to show them. They are shared: copy one before changing it. */
    public static Collection<NpcAnimation> list() { return ALL.values(); }

    /** The animation, or null. */
    public static NpcAnimation get(NamespacedId id) { return id == null ? null : ALL.get(id); }

    private static Map<NamespacedId, NpcAnimation> all() {
        Map<NamespacedId, NpcAnimation> all = new LinkedHashMap<>();
        for (NpcAnimation one : new NpcAnimation[] {
                make("wave", "Wave", Playback.ONCE,
                        pose(8).turn(RIGHT_ARM, at(0, 0, 150)),
                        pose(4).turn(RIGHT_ARM, at(0, 0, 125)),
                        pose(4).turn(RIGHT_ARM, at(0, 0, 165)),
                        pose(4).turn(RIGHT_ARM, at(0, 0, 125)),
                        pose(4).turn(RIGHT_ARM, at(0, 0, 165)),
                        pose(4).turn(RIGHT_ARM, at(0, 0, 140))),
                make("bow", "Bow", Playback.ONCE,
                        held(10, 14).turn(BODY, at(48, 0, 0)).turn(HEAD, at(12, 0, 0))
                                .turn(RIGHT_ARM, at(-48, -25, 0)).turn(LEFT_ARM, at(20, 0, -10))),
                make("yes", "Nod", Playback.ONCE,
                        pose(5).turn(HEAD, at(25, 0, 0)), pose(5).turn(HEAD, at(-8, 0, 0)),
                        pose(5).turn(HEAD, at(25, 0, 0)), pose(5).turn(HEAD, at(0, 0, 0))),
                make("no", "Shake head", Playback.ONCE,
                        pose(4).turn(HEAD, at(5, 35, 0)), pose(6).turn(HEAD, at(5, -35, 0)),
                        pose(6).turn(HEAD, at(5, 35, 0)), pose(6).turn(HEAD, at(5, -35, 0))),
                make("point", "Point", Playback.ONCE,
                        paced(6, 24, Pace.SLOW_DOWN).turn(RIGHT_ARM, at(-90, 0, 0)).turn(BODY, at(4, 0, 0))),
                make("cheer", "Cheer", Playback.REPEAT,
                        paced(6, 0, Pace.SLOW_DOWN).turn(RIGHT_ARM, at(-175, 0, -22)).turn(LEFT_ARM, at(-175, 0, 22))
                                .turn(HEAD, at(-15, 0, 0)).move(at(0, 4, 0)),
                        paced(6, 2, Pace.SPEED_UP).turn(RIGHT_ARM, at(-150, 0, -30)).turn(LEFT_ARM, at(-150, 0, 30))
                                .turn(HEAD, at(-5, 0, 0)).move(at(0, 0, 0))),
                make("clap", "Clap", Playback.REPEAT,
                        pose(4).turn(RIGHT_ARM, at(-75, 15, 0)).turn(LEFT_ARM, at(-75, -15, 0)),
                        paced(3, 1, Pace.SPEED_UP).turn(RIGHT_ARM, at(-75, -28, 0)).turn(LEFT_ARM, at(-75, 28, 0))),
                make("hug", "Hug", Playback.ONCE,
                        pose(8).turn(RIGHT_ARM, at(-85, 35, 0)).turn(LEFT_ARM, at(-85, -35, 0)).turn(BODY, at(6, 0, 0)),
                        held(7, 16).turn(RIGHT_ARM, at(-85, -32, 0)).turn(LEFT_ARM, at(-80, 32, 0))
                                .turn(BODY, at(14, 0, 0))),
                make("dance", "Dance", Playback.REPEAT,
                        pose(6).turn(RIGHT_ARM, at(-165, 0, -15)).turn(LEFT_ARM, at(-40, 0, -30))
                                .turn(BODY, at(0, 12, 8)).turn(RIGHT_LEG, at(-22, 0, 4)).turn(LEFT_LEG, at(8, 0, -4))
                                .move(at(1, 1, 0)),
                        pose(6).turn(RIGHT_ARM, at(-100, 0, 30)).turn(LEFT_ARM, at(-100, 0, -30))
                                .turn(BODY, at(8, 0, 0)).move(at(0, -0.5f, 0)),
                        pose(6).turn(RIGHT_ARM, at(-40, 0, 30)).turn(LEFT_ARM, at(-165, 0, 15))
                                .turn(BODY, at(0, -12, -8)).turn(RIGHT_LEG, at(8, 0, 4)).turn(LEFT_LEG, at(-22, 0, -4))
                                .move(at(-1, 1, 0)),
                        pose(6).turn(RIGHT_ARM, at(-100, 0, 30)).turn(LEFT_ARM, at(-100, 0, -30))
                                .turn(BODY, at(8, 0, 0)).move(at(0, -0.5f, 0))),
                make("hammer", "Hammer", Playback.REPEAT,
                        held(9, 2).turn(RIGHT_ARM, at(-160, 0, 5)).turn(LEFT_ARM, at(-50, 25, 0))
                                .turn(BODY, at(-4, 12, 0)).turn(HEAD, at(18, -8, 0)),
                        paced(4, 4, Pace.SPEED_UP).turn(RIGHT_ARM, at(-60, -10, 0)).turn(LEFT_ARM, at(-50, 25, 0))
                                .turn(BODY, at(16, -8, 0)).turn(HEAD, at(18, 4, 0))),
                make("sweep", "Sweep", Playback.REPEAT,
                        pose(12).turn(RIGHT_ARM, at(-60, -25, 0)).turn(LEFT_ARM, at(-40, 30, 0))
                                .turn(BODY, at(14, 28, 0)).turn(HEAD, at(20, -10, 0)),
                        pose(12).turn(RIGHT_ARM, at(-40, -30, 0)).turn(LEFT_ARM, at(-60, 25, 0))
                                .turn(BODY, at(14, -28, 0)).turn(HEAD, at(20, 10, 0))),
                make("stir", "Stir a pot", Playback.REPEAT,
                        steady(7).turn(RIGHT_ARM, at(-55, 12, 0)).turn(LEFT_ARM, at(-30, 20, 0)).turn(BODY, at(10, 0, 0)),
                        steady(7).turn(RIGHT_ARM, at(-70, -8, 0)).turn(LEFT_ARM, at(-30, 20, 0)).turn(BODY, at(12, 0, 0)),
                        steady(7).turn(RIGHT_ARM, at(-55, -28, 0)).turn(LEFT_ARM, at(-30, 20, 0)).turn(BODY, at(10, 0, 0)),
                        steady(7).turn(RIGHT_ARM, at(-42, -8, 0)).turn(LEFT_ARM, at(-30, 20, 0)).turn(BODY, at(8, 0, 0))),
                make("drink", "Drink", Playback.ONCE,
                        held(8, 2).turn(RIGHT_ARM, at(-80, -25, 0)).turn(HEAD, at(0, 0, 0)),
                        held(6, 14).turn(RIGHT_ARM, at(-105, -30, 0)).turn(HEAD, at(-22, 0, 0)),
                        pose(6).turn(RIGHT_ARM, at(-70, -20, 0)).turn(HEAD, at(5, 0, 0))),
                make("look_around", "Look round", Playback.REPEAT,
                        held(12, 16).turn(HEAD, at(0, -50, 0)), held(16, 16).turn(HEAD, at(-5, 50, 0)),
                        held(12, 20).turn(HEAD, at(5, 0, 0))),
                make("think", "Think", Playback.REPEAT,
                        held(14, 24).turn(RIGHT_ARM, at(-100, -34, 0)).turn(LEFT_ARM, at(-42, 48, 0))
                                .turn(HEAD, at(12, 8, 0)),
                        held(14, 24).turn(RIGHT_ARM, at(-97, -34, 0)).turn(LEFT_ARM, at(-42, 48, 0))
                                .turn(HEAD, at(4, -14, 6))),
                make("cry", "Cry", Playback.REPEAT,
                        steady(4).turn(RIGHT_ARM, at(-108, -30, 0)).turn(LEFT_ARM, at(-108, 30, 0))
                                .turn(HEAD, at(28, 0, 0)).turn(BODY, at(12, 0, 0)),
                        steady(4).turn(RIGHT_ARM, at(-104, -30, 0)).turn(LEFT_ARM, at(-104, 30, 0))
                                .turn(HEAD, at(33, 0, 0)).turn(BODY, at(16, 0, 0))),
                make("aim", "Aim", Playback.STAY,
                        pose(6).turn(RIGHT_ARM, at(-90, -8, 0)).turn(LEFT_ARM, at(-90, 34, 0))),
                make("sit_on_ground", "Sit down", Playback.STAY,
                        pose(10).turn(RIGHT_LEG, at(-90, 14, 0)).turn(LEFT_LEG, at(-90, -14, 0))
                                .turn(RIGHT_ARM, at(-22, 0, 4)).turn(LEFT_ARM, at(-22, 0, -4))
                                .move(at(0, -10, 0))),
                make("lie_down", "Lie down", Playback.STAY,
                        pose(14).turn(WHOLE, at(-90, 0, 0)).move(at(0, -10, 0))
                                .turn(HEAD, at(0, 0, 0)).turn(RIGHT_ARM, at(0, 0, 6)).turn(LEFT_ARM, at(0, 0, -6))
                                .turn(RIGHT_LEG, at(0, 0, 3)).turn(LEFT_LEG, at(0, 0, -3))),
                make("crawl", "Crawl", Playback.REPEAT,
                        pose(10).turn(WHOLE, at(90, 0, 0)).move(at(0, -10, 0)).turn(HEAD, at(-60, 0, 0))
                                .turn(RIGHT_ARM, at(-172, 0, 8)).turn(LEFT_ARM, at(-125, 0, -30))
                                .turn(RIGHT_LEG, at(0, 0, 4)).turn(LEFT_LEG, at(0, 0, -26)),
                        pose(10).turn(WHOLE, at(90, 0, 0)).move(at(0, -10, 0)).turn(HEAD, at(-60, 0, 0))
                                .turn(RIGHT_ARM, at(-125, 0, 30)).turn(LEFT_ARM, at(-172, 0, -8))
                                .turn(RIGHT_LEG, at(0, 0, 26)).turn(LEFT_LEG, at(0, 0, -4))),
                make("somersault", "Somersault", Playback.ONCE,
                        pose(5).turn(WHOLE, at(0, 0, 0)).move(at(0, -3, 0)).turn(BODY, at(25, 0, 0))
                                .turn(RIGHT_ARM, at(40, 0, 0)).turn(LEFT_ARM, at(40, 0, 0))
                                .turn(RIGHT_LEG, at(-20, 0, 0)).turn(LEFT_LEG, at(-20, 0, 0)),
                        paced(7, 0, Pace.STEADY).turn(WHOLE, at(-180, 0, 0)).move(at(0, 18, 0)).turn(BODY, at(25, 0, 0))
                                .turn(RIGHT_ARM, at(-70, 0, 0)).turn(LEFT_ARM, at(-70, 0, 0))
                                .turn(RIGHT_LEG, at(-80, 0, 0)).turn(LEFT_LEG, at(-80, 0, 0)),
                        paced(7, 0, Pace.STEADY).turn(WHOLE, at(-360, 0, 0)).move(at(0, 0, 0)).turn(BODY, at(20, 0, 0))
                                .turn(RIGHT_ARM, at(-30, 0, 20)).turn(LEFT_ARM, at(-30, 0, -20))
                                .turn(RIGHT_LEG, at(-10, 0, 0)).turn(LEFT_LEG, at(-10, 0, 0))),
                make("slam_ready", "Raise for a slam", Playback.STAY,
                        paced(14, 0, Pace.SLOW_DOWN).turn(RIGHT_ARM, at(-185, 0, -12)).turn(LEFT_ARM, at(-185, 0, 12))
                                .turn(BODY, at(-14, 0, 0)).turn(HEAD, at(-12, 0, 0))
                                .turn(RIGHT_LEG, at(-14, 0, 5)).turn(LEFT_LEG, at(16, 0, -5))),
                make("slam", "Slam", Playback.ONCE,
                        paced(3, 10, Pace.SPEED_UP).turn(RIGHT_ARM, at(-52, 14, 0)).turn(LEFT_ARM, at(-52, -14, 0))
                                .turn(BODY, at(44, 0, 0)).turn(HEAD, at(-10, 0, 0)).move(at(0, -3, 0))
                                .turn(RIGHT_LEG, at(-34, 0, 5)).turn(LEFT_LEG, at(26, 0, -5))),
                make("roar_ready", "Take a deep breath", Playback.STAY,
                        paced(12, 0, Pace.SLOW_DOWN).turn(RIGHT_ARM, at(-48, 42, 24)).turn(LEFT_ARM, at(-48, -42, -24))
                                .turn(BODY, at(-18, 0, 0)).turn(HEAD, at(-32, 0, 0))),
                make("roar", "Roar", Playback.ONCE,
                        paced(4, 4, Pace.SPEED_UP).turn(RIGHT_ARM, at(38, 0, 58)).turn(LEFT_ARM, at(38, 0, -58))
                                .turn(BODY, at(24, 0, 0)).turn(HEAD, at(-26, 0, 0))
                                .turn(RIGHT_LEG, at(-20, 0, 8)).turn(LEFT_LEG, at(18, 0, -8)),
                        pose(2).turn(RIGHT_ARM, at(34, 0, 62)).turn(LEFT_ARM, at(34, 0, -62))
                                .turn(BODY, at(26, 0, 0)).turn(HEAD, at(-28, 7, 0))
                                .turn(RIGHT_LEG, at(-20, 0, 8)).turn(LEFT_LEG, at(18, 0, -8)),
                        pose(2).turn(RIGHT_ARM, at(38, 0, 58)).turn(LEFT_ARM, at(38, 0, -58))
                                .turn(BODY, at(24, 0, 0)).turn(HEAD, at(-28, -7, 0))
                                .turn(RIGHT_LEG, at(-20, 0, 8)).turn(LEFT_LEG, at(18, 0, -8)),
                        held(2, 6).turn(RIGHT_ARM, at(34, 0, 60)).turn(LEFT_ARM, at(34, 0, -60))
                                .turn(BODY, at(25, 0, 0)).turn(HEAD, at(-28, 0, 0))
                                .turn(RIGHT_LEG, at(-20, 0, 8)).turn(LEFT_LEG, at(18, 0, -8))),
                make("charge_ready", "Ready to charge", Playback.REPEAT,
                        pose(8).turn(RIGHT_ARM, at(44, 0, 14)).turn(LEFT_ARM, at(-58, 0, -8)).turn(BODY, at(34, 0, 0))
                                .turn(HEAD, at(-24, 0, 0)).turn(RIGHT_LEG, at(32, 0, 0)).turn(LEFT_LEG, at(-22, 0, 0)),
                        pose(6).turn(RIGHT_ARM, at(48, 0, 14)).turn(LEFT_ARM, at(-62, 0, -8)).turn(BODY, at(38, 0, 0))
                                .turn(HEAD, at(-28, 0, 0)).turn(RIGHT_LEG, at(4, 0, 0)).turn(LEFT_LEG, at(-22, 0, 0))),
                make("charge", "Charge", Playback.STAY,
                        pose(4).turn(RIGHT_ARM, at(-78, -24, 0)).turn(LEFT_ARM, at(-78, 24, 0)).turn(BODY, at(36, 0, 0))
                                .turn(HEAD, at(-18, 0, 0))),
                make("call_down", "Call down", Playback.STAY,
                        paced(12, 0, Pace.SLOW_DOWN).turn(RIGHT_ARM, at(-168, 0, -34)).turn(LEFT_ARM, at(-168, 0, 34))
                                .turn(HEAD, at(-34, 0, 0)).turn(BODY, at(-8, 0, 0))),
                make("guard_up", "Raise the guard", Playback.STAY,
                        pose(6).turn(RIGHT_ARM, at(-96, -42, 0)).turn(LEFT_ARM, at(-96, 42, 0)).turn(BODY, at(12, 0, 0))
                                .turn(HEAD, at(14, 0, 0)).move(at(0, -1, 0))
                                .turn(RIGHT_LEG, at(-14, 0, 5)).turn(LEFT_LEG, at(14, 0, -5)))}) {
            all.put(one.getId(), one);
        }
        return Collections.unmodifiableMap(all);
    }

    private static NpcAnimation make(String path, String name, Playback playback, AnimationPose... poses) {
        NpcAnimation animation = new NpcAnimation(NamespacedId.of("storynpcs", path), name, playback);
        for (AnimationPose pose : poses) animation.add(pose);
        return animation;
    }

    private static AnimationPose pose(int ticks) { return new AnimationPose(ticks); }

    private static AnimationPose steady(int ticks) { return paced(ticks, 0, Pace.STEADY); }

    private static AnimationPose held(int ticks, int hold) { return paced(ticks, hold, Pace.SMOOTH); }

    private static AnimationPose paced(int ticks, int hold, Pace pace) {
        AnimationPose pose = new AnimationPose(ticks);
        pose.setHold(hold);
        pose.setPace(pace);
        return pose;
    }

    private static Turn at(float x, float y, float z) { return new Turn(x, y, z); }
}
