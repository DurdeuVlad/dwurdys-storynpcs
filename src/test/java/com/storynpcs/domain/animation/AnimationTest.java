package com.storynpcs.domain.animation;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import org.joml.Matrix3f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Collection;

import static com.storynpcs.domain.animation.AnimatedPart.BODY;
import static com.storynpcs.domain.animation.AnimatedPart.HEAD;
import static com.storynpcs.domain.animation.AnimatedPart.LEFT_ARM;
import static com.storynpcs.domain.animation.AnimatedPart.LEFT_LEG;
import static com.storynpcs.domain.animation.AnimatedPart.RIGHT_ARM;
import static com.storynpcs.domain.animation.AnimatedPart.RIGHT_LEG;
import static com.storynpcs.domain.animation.AnimatedPart.WHOLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AnimationTest {

    private static final NamespacedId ID = NamespacedId.of("town:drink");
    private final AnimationFrame frame = new AnimationFrame();

    /** Lifts the right arm to 100 in 10 ticks, holds it for 5, and goes on to 50 in 10. */
    private static NpcAnimation lift(Playback playback) {
        AnimationPose up = new AnimationPose(10).turn(RIGHT_ARM, new Turn(-100, 0, 0));
        up.setHold(5);
        up.setPace(Pace.STEADY);
        AnimationPose half = new AnimationPose(10).turn(RIGHT_ARM, new Turn(-50, 0, 0));
        half.setPace(Pace.STEADY);
        return new NpcAnimation(ID, "Lift", playback).add(up).add(half);
    }

    private float arm(NpcAnimation animation, double ticks) {
        AnimationSampler.sample(animation, ticks, animation.getPlayback(), frame);
        return frame.turn(RIGHT_ARM, 0);
    }

    // ---- files ----

    @Test
    void aFileIsReadAsItIsDocumented() {
        var registry = new DefinitionRegistry();
        var result = ValidationResult.valid();
        var animation = new YamlDefinitionLoader(registry).loadAnimation("""
                id: town:drink
                name: Drink
                playback: once
                poses:
                  - ticks: 8
                    parts:
                      right_arm: [-95, 20, 0]
                      head: [-10, 0, 0]
                  - ticks: 12
                    hold: 20
                    pace: slow_down
                    parts:
                      right_arm: [-120.5, 30, 0]
                    move: [0, -2, 1]
                """, "drink.yaml", result);

        assertThat(result.getDiagnostics()).isEmpty();
        assertThat(registry.getAnimation(ID)).containsSame(animation);
        assertThat(animation.length()).isEqualTo(40);
        assertThat(animation.getPoses().get(0).getPace()).isEqualTo(Pace.SMOOTH);
        assertThat(animation.getPoses().get(1).turnOf(RIGHT_ARM)).isEqualTo(new Turn(-120.5f, 30, 0));
        assertThat(animation.getPoses().get(1).getMove()).isEqualTo(new Turn(0, -2, 1));
        assertThat(animation.uses(HEAD)).isTrue();
        assertThat(animation.uses(WHOLE)).as("moving is a part of the whole figure").isTrue();
        assertThat(animation.uses(LEFT_LEG)).isFalse();
    }

    @Test
    void aBadFileSaysWhatIsWrongAndIsNotUsed() {
        for (String[] bad : new String[][] {
                {"poses: []", "at least one pose"},
                {"poses: [{ticks: 500}]", "'ticks' must be from 0 to 200"},
                {"poses: [{parts: {head: [1000, 0, 0]}}]", "'head' must stay within 720 degrees"},
                {"poses: [{parts: {tail: [0, 0, 0]}}]", "right_arm"},
                {"poses: [{parts: {head: [1, 2]}}]", "three numbers"},
                {"playback: forever\nposes: [{}]", "repeat, once, stay"}}) {
            var registry = new DefinitionRegistry();
            var result = ValidationResult.valid();
            new YamlDefinitionLoader(registry).loadAnimation("id: town:drink\n" + bad[0], "drink.yaml", result);
            assertThat(result.getErrors()).as(bad[0]).isNotEmpty();
            assertThat(result.getErrors().get(0).message()).as(bad[0]).contains(bad[1]);
            assertThat(registry.getAllAnimations()).as(bad[0]).isEmpty();
        }
    }

    static Collection<NpcAnimation> ready() { return ReadyAnimations.list(); }

    @ParameterizedTest
    @MethodSource("ready")
    void readyAnimationsAreValidAndTravel(NpcAnimation ready) {
        assertThat(ready.validate().getDiagnostics()).isEmpty();
        String json = NpcAnimationSerde.toJson(ready);
        var received = NpcAnimationSerde.fromJson(json).orElseThrow();
        assertThat(NpcAnimationSerde.toJson(received)).isEqualTo(json);
    }

    @Test
    void whatCannotBePlayedIsNotReceived() {
        assertThat(NpcAnimationSerde.fromJson("")).isEmpty();
        assertThat(NpcAnimationSerde.fromJson("{")).isEmpty();
        assertThat(NpcAnimationSerde.fromJson("{\"id\":\"a:b\",\"poses\":[]}")).isEmpty();
        assertThat(NpcAnimationSerde.fromJson("{\"id\":\"a:b\",\"poses\":[null]}")).isEmpty();
    }

    // ---- playing ----

    @Test
    void posesFollowEachOtherInTime() {
        NpcAnimation lift = lift(Playback.REPEAT);
        AnimationSampler.sample(lift, 5, Playback.REPEAT, frame);
        assertThat(frame.weight(RIGHT_ARM)).as("half way out of the natural movement").isEqualTo(0.5f);
        assertThat(frame.weight(LEFT_ARM)).as("a part that no pose names").isZero();
        assertThat(arm(lift, 10)).isEqualTo(-100);
        assertThat(arm(lift, 14)).as("held").isEqualTo(-100);
        assertThat(arm(lift, 20)).isEqualTo(-75);
        assertThat(arm(lift, 30)).as("the next round comes from the last pose").isEqualTo(-75);
        assertThat(frame.weight(RIGHT_ARM)).isEqualTo(1);
    }

    @Test
    void theEndIsAsTheAuthorChose() {
        assertThat(arm(lift(Playback.STAY), 1000)).isEqualTo(-50);
        assertThat(frame.weight(RIGHT_ARM)).isEqualTo(1);
        AnimationSampler.sample(lift(Playback.ONCE), 25 + AnimationSampler.CHANGE_TICKS, Playback.ONCE, frame);
        assertThat(frame.isNatural()).isTrue();
        assertThat(AnimationSampler.isOver(lift(Playback.ONCE), 29)).isFalse();
        assertThat(AnimationSampler.isOver(lift(Playback.ONCE), 30)).isTrue();
    }

    @ParameterizedTest
    @EnumSource(Pace.class)
    void everyPaceStartsAndArrives(Pace pace) {
        assertThat(pace.at(0)).isZero();
        assertThat(pace.at(1)).isEqualTo(1);
        assertThat(pace.at(2)).isEqualTo(1);
    }

    @Test
    void posesWithoutTimeDoNotBreakAnything() {
        NpcAnimation still = new NpcAnimation(ID, "", Playback.REPEAT)
                .add(new AnimationPose(0).turn(HEAD, new Turn(20, 0, 0)));
        AnimationSampler.sample(still, 7.5, Playback.REPEAT, frame);
        assertThat(frame.turn(HEAD, 0)).isEqualTo(20);
    }

    // ---- from one animation to the next ----

    @Test
    void anAnimationThatIsStoppedFadesOut() {
        AnimationView view = new AnimationView();
        var playing = new AnimationView.Playing("lift", lift(Playback.STAY), 0, Playback.STAY);
        view.at(null, 0);
        for (int tick = 0; tick <= 40; tick++) view.at(playing, tick);
        float last = 1;
        for (double tick = 40; tick <= 46; tick += 0.5) {
            AnimationFrame now = view.at(null, tick);
            assertThat(now.weight(RIGHT_ARM)).isLessThanOrEqualTo(last).isGreaterThan(last - 0.2f);
            assertThat(now.isNatural() || now.turn(RIGHT_ARM, 0) == -50).isTrue();
            last = now.weight(RIGHT_ARM);
        }
        assertThat(last).isZero();
    }

    @Test
    void oneAnimationGoesOverIntoAnotherWithoutAJump() {
        AnimationView view = new AnimationView();
        var first = new AnimationView.Playing("a", lift(Playback.STAY), 0, Playback.STAY);
        for (int tick = 0; tick <= 40; tick++) view.at(first, tick);
        NpcAnimation down = new NpcAnimation(ID, "", Playback.STAY)
                .add(new AnimationPose(10).turn(RIGHT_ARM, new Turn(30, 0, 0)));
        var second = new AnimationView.Playing("b", down, 40, Playback.STAY);
        float last = -50;
        for (double tick = 40; tick <= 52; tick += 0.5) {
            AnimationFrame now = view.at(second, tick);
            assertThat(now.weight(RIGHT_ARM)).as("tick " + tick).isEqualTo(1);
            assertThat(now.turn(RIGHT_ARM, 0)).as("tick " + tick).isBetween(last - 0.01f, last + 8);
            last = now.turn(RIGHT_ARM, 0);
        }
        assertThat(last).isEqualTo(30);
    }

    @Test
    void oneThatIsAlreadyRunningComesInGently() {
        AnimationView view = new AnimationView();
        view.at(null, 99);
        var standing = new AnimationView.Playing("standing", lift(Playback.REPEAT), 50, Playback.REPEAT);
        assertThat(view.at(standing, 100).weight(RIGHT_ARM)).isLessThan(0.05f);
        assertThat(view.at(standing, 106).weight(RIGHT_ARM)).isEqualTo(1);
    }

    // ---- the figure ----

    private static FigurePose posed(AnimationPose pose) {
        AnimationFrame frame = new AnimationFrame();
        AnimationSampler.still(new NpcAnimation(ID, "", Playback.STAY).add(pose), 0, frame);
        FigurePose figure = new FigurePose();
        figure.apply(frame);
        return figure;
    }

    private static void at(Vector3f point, double x, double y, double z) {
        assertThat(point.x).isCloseTo((float) x, within(0.01f));
        assertThat(point.y).isCloseTo((float) y, within(0.01f));
        assertThat(point.z).isCloseTo((float) z, within(0.01f));
    }

    @Test
    void aBentBodyTakesHeadAndArmsAlong() {
        FigurePose bow = posed(new AnimationPose().turn(BODY, new Turn(90, 0, 0)));
        at(bow.position(HEAD), 0, 12, -12); // the neck is now in front of the hips
        at(bow.position(RIGHT_ARM), -5, 12, -10);
        at(bow.position(RIGHT_LEG), -1.9, 12, 0);
        assertThat(Math.toDegrees(bow.angles(HEAD).x)).isCloseTo(90, within(0.1));
        assertThat(bow.angles(RIGHT_LEG).x).isZero();
    }

    @Test
    void theWholeFigureTurnsAroundItsHipsAndMoves() {
        FigurePose lying = posed(new AnimationPose().turn(WHOLE, new Turn(-90, 0, 0)).move(new Turn(1, 3, 2)));
        at(lying.position(HEAD), 1, 9, 10); // behind the hips, 3 up, 2 forward and 1 to the left
        assertThat(Math.toDegrees(lying.angles(LEFT_LEG).x)).isCloseTo(-90, within(0.1));
    }

    @Test
    void aWalkIsKeptWhereTheAnimationDoesNotReach() {
        FigurePose figure = new FigurePose();
        figure.angles(RIGHT_LEG).x = 0.7f;
        AnimationFrame wave = new AnimationFrame();
        AnimationSampler.sample(ReadyAnimations.get(NamespacedId.of("storynpcs:wave")), 8, Playback.ONCE, wave);
        figure.apply(wave);
        assertThat(figure.angles(RIGHT_LEG).x).isEqualTo(0.7f);
        assertThat(Math.toDegrees(figure.angles(RIGHT_ARM).z)).isCloseTo(150, within(0.1));
    }

    @Test
    void turningByHandIsWhatOneSees() {
        AnimationPose pose = new AnimationPose().turn(WHOLE, new Turn(10, 70, 0)).turn(BODY, new Turn(30, 0, 20))
                .turn(RIGHT_ARM, new Turn(-60, 15, 40));
        Matrix3f by = new Matrix3f().rotationXYZ(0.4f, -0.3f, 0.9f);
        for (AnimatedPart part : AnimatedPart.values()) {
            Matrix3f before = seen(posed(pose), part);
            AnimationPose after = pose.copy();
            after.turn(part, FigurePose.turned(pose, part, by, pose.turnOf(part)));
            Matrix3f expected = new Matrix3f(by).mul(before);
            assertThat(seen(posed(after), part).equals(expected, 0.001f)).as(part.wire()).isTrue();
        }
    }

    /** For the whole figure a leg shows how it is turned, since nothing else turns it here. */
    private static Matrix3f seen(FigurePose figure, AnimatedPart part) {
        Vector3f angles = figure.angles(part == WHOLE ? LEFT_LEG : part);
        return new Matrix3f().rotationZYX(angles.z, angles.y, angles.x);
    }

    @Test
    void turningOnPastHalfACircleKeepsCounting() {
        AnimationPose pose = new AnimationPose().turn(RIGHT_ARM, new Turn(-170, 0, 0));
        Matrix3f by = new Matrix3f().rotationX((float) Math.toRadians(-30));
        assertThat(FigurePose.turned(pose, RIGHT_ARM, by, pose.turnOf(RIGHT_ARM)).x()).isCloseTo(-200, within(0.1f));
    }

    @Test
    void mirroringSwapsTheSides() {
        AnimationPose pose = new AnimationPose().turn(RIGHT_ARM, new Turn(-90, 10, 20)).turn(HEAD, new Turn(5, 30, 0))
                .move(new Turn(4, 1, 2));
        FigurePose before = posed(pose);
        pose.mirror();
        FigurePose after = posed(pose);
        assertThat(pose.getParts()).containsOnlyKeys(LEFT_ARM, HEAD);
        assertThat(pose.getMove()).isEqualTo(new Turn(-4, 1, 2));
        Vector3f arm = before.position(RIGHT_ARM);
        at(after.position(LEFT_ARM), -arm.x, arm.y, arm.z);
        assertThat(after.angles(LEFT_ARM).z).isCloseTo(-before.angles(RIGHT_ARM).z, within(0.001f));
    }

    // ---- what a client knows ----

    @Test
    void anAnimationOfTheWorldWinsOverOneOfTheMod() {
        var library = new AnimationLibrary();
        NamespacedId wave = NamespacedId.of("storynpcs:wave");
        assertThat(library.get(wave).getName()).isEqualTo("Wave");
        assertThat(library.isOwn(wave)).isFalse();
        library.add(java.util.List.of(new AnimationLibrary.Entry(
                new NpcAnimation(wave, "Big wave", Playback.ONCE).add(new AnimationPose()), 3)));
        assertThat(library.get(wave).getName()).isEqualTo("Big wave");
        assertThat(library.revision(wave)).isEqualTo(3);
        library.clear();
        assertThat(library.get(wave).getName()).isEqualTo("Wave");
        assertThat(library.get(null)).isNull();
    }
}
