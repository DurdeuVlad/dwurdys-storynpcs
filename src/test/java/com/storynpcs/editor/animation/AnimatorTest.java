package com.storynpcs.editor.animation;

import com.storynpcs.domain.animation.AnimatedPart;
import com.storynpcs.domain.animation.AnimationFrame;
import com.storynpcs.domain.animation.AnimationPose;
import com.storynpcs.domain.animation.AnimationSampler;
import com.storynpcs.domain.animation.FigurePose;
import com.storynpcs.domain.animation.NpcAnimation;
import com.storynpcs.domain.animation.Playback;
import com.storynpcs.domain.animation.ReadyAnimations;
import com.storynpcs.domain.animation.Turn;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.editor.animation.AnimatorSession.Outcome;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static com.storynpcs.domain.animation.AnimatedPart.BODY;
import static com.storynpcs.domain.animation.AnimatedPart.HEAD;
import static com.storynpcs.domain.animation.AnimatedPart.LEFT_ARM;
import static com.storynpcs.domain.animation.AnimatedPart.RIGHT_ARM;
import static com.storynpcs.domain.animation.AnimatedPart.WHOLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AnimatorTest {

    private final AnimatorSession session = AnimatorSession.create("town", "Drink Tea!", null);

    private List<Float> headTurns() {
        return session.animation().getPoses().stream().map(pose -> pose.turnOf(HEAD).y()).toList();
    }

    // ---- poses ----

    @Test
    void aNewAnimationIsAFigureThatStands() {
        assertThat(session.animation().getPoses()).hasSize(1);
        assertThat(session.animation().validate().hasErrors()).isFalse();
        assertThat(session.isDirty()).isFalse();
        assertThat(session.canDeletePose()).isFalse();
        session.deletePose();
        assertThat(session.animation().getPoses()).hasSize(1);
    }

    @Test
    void aNewPoseStartsLikeTheOneBefore() {
        session.turn(HEAD, new Turn(0, 10, 0));
        session.addPose();
        assertThat(session.poseIndex()).isEqualTo(1);
        session.turn(HEAD, new Turn(0, 20, 0));
        session.addPose();
        session.turn(HEAD, new Turn(0, 30, 0));
        assertThat(headTurns()).containsExactly(10f, 20f, 30f);

        session.placePose(0);
        assertThat(headTurns()).containsExactly(30f, 10f, 20f);
        assertThat(session.poseIndex()).isZero();
        session.copyPose();
        session.selectPose(2);
        session.pastePose();
        assertThat(headTurns()).containsExactly(30f, 10f, 20f, 30f);
        session.deletePose();
        assertThat(headTurns()).containsExactly(30f, 10f, 20f);
        assertThat(session.poseIndex()).isEqualTo(2);
    }

    @Test
    void valuesStayWhereTheServerTakesThem() {
        session.turn(HEAD, new Turn(10_000, 0.4f, -10_000));
        session.move(new Turn(500, 0, 0));
        session.setTicks(100_000);
        session.setHold(-5);
        for (int i = 0; i < 100; i++) session.addPose();
        assertThat(session.animation().validate().getDiagnostics()).isEmpty();
        assertThat(session.pose().turnOf(HEAD).y()).isZero();
        assertThat(session.animation().getPoses()).hasSize(NpcAnimation.MAX_POSES);
    }

    @Test
    void lettingGoOfAPartIsForTheWholeAnimation() {
        session.turn(HEAD, new Turn(0, 10, 0));
        session.move(new Turn(0, 5, 0));
        session.addPose();
        session.release(HEAD);
        assertThat(session.animation().uses(HEAD)).isFalse();
        session.release(WHOLE);
        assertThat(session.animation().uses(WHOLE)).isFalse();
    }

    // ---- undo ----

    @Test
    void oneDragIsOneStepBack() {
        for (int i = 1; i <= 5; i++) session.turn(HEAD, new Turn(0, i, 0));
        session.settle();
        for (int i = 6; i <= 9; i++) session.turn(HEAD, new Turn(0, i, 0));
        session.undo();
        assertThat(headTurns()).containsExactly(5f);
        session.undo();
        assertThat(headTurns()).containsExactly(0f);
        assertThat(session.canUndo()).isFalse();
        session.redo();
        session.redo();
        assertThat(headTurns()).containsExactly(9f);
        assertThat(session.canRedo()).isFalse();
    }

    @Test
    void undoBringsBackTheChosenPoseAndNeverPointsBesideTheRow() {
        session.addPose();
        session.addPose();
        session.undo();
        session.undo();
        assertThat(session.poseIndex()).isZero();
        assertThat(session.pose()).isNotNull();
        session.redo();
        assertThat(session.poseIndex()).isEqualTo(1);
    }

    @Test
    void whatChangesNothingIsNoStep() {
        session.turn(HEAD, new Turn(0, 5, 0));
        session.settle();
        session.turn(HEAD, new Turn(0, 5, 0));
        session.undo();
        assertThat(session.canUndo()).isFalse();
    }

    // ---- saving ----

    @Test
    void theIdFollowsFromTheNameUntilItIsSaved() {
        NamespacedId taken = NamespacedId.of("town:drink_tea");
        var save = session.submit(taken::equals);
        assertThat(save.id()).isEqualTo("town:drink_tea_2");
        assertThat(session.isSaving()).isTrue();
        assertThat(session.onResult(UUID.randomUUID(), true, 4)).isEqualTo(Outcome.NOT_OURS);
        assertThat(session.onResult(save.requestId(), true, 1)).isEqualTo(Outcome.SAVED);
        assertThat(session.isNew()).isFalse();
        assertThat(session.isDirty()).isFalse();

        session.rename("Drink coffee");
        assertThat(session.isDirty()).isTrue();
        var again = session.submit(id -> false);
        assertThat(again.id()).isEqualTo("town:drink_tea_2");
        assertThat(again.expectedRevision()).isEqualTo(1);
        assertThat(session.onResult(again.requestId(), false, 7)).isEqualTo(Outcome.REJECTED);
        assertThat(session.isDirty()).isTrue();
        assertThat(session.submit(id -> false).expectedRevision()).isEqualTo(7);
    }

    @Test
    void undoAfterSavingKeepsTheFile() {
        session.turn(HEAD, new Turn(0, 5, 0));
        var save = session.submit(id -> false);
        session.onResult(save.requestId(), true, 1);
        session.undo();
        assertThat(session.submit(id -> false).id()).isEqualTo("town:drink_tea");
    }

    @Test
    void everyNameMakesAnId() {
        assertThat(AnimatorSession.freeId("a", "Însetat  și obosit", id -> false).toString())
                .isEqualTo("a:insetat_si_obosit");
        assertThat(AnimatorSession.freeId("a", "跳舞", id -> false).toString()).isEqualTo("a:animation");
    }

    @Test
    void deletingIsAnswered() {
        var edited = AnimatorSession.edit(ReadyAnimations.list().iterator().next(), 3);
        var delete = edited.submitDelete();
        assertThat(delete.json()).isEmpty();
        assertThat(delete.expectedRevision()).isEqualTo(3);
        assertThat(edited.onResult(delete.requestId(), true, 4)).isEqualTo(Outcome.DELETED);
    }

    @Test
    void aCopyLeavesTheReadyOneAlone() {
        NpcAnimation wave = ReadyAnimations.get(NamespacedId.of("storynpcs:wave"));
        var copy = AnimatorSession.create("town", "My wave", wave);
        copy.turn(RIGHT_ARM, new Turn(1, 2, 3));
        assertThat(wave.getPoses().get(0).turnOf(RIGHT_ARM)).isNotEqualTo(new Turn(1, 2, 3));
        assertThat(copy.animation().getPlayback()).isEqualTo(Playback.ONCE);
    }

    // ---- the figure on the screen ----

    private static FigurePose posed(AnimationPose pose) {
        AnimationFrame frame = new AnimationFrame();
        AnimationSampler.still(new NpcAnimation(null, "", Playback.STAY).add(pose), 0, frame);
        FigurePose figure = new FigurePose();
        figure.apply(frame);
        return figure;
    }

    /** From the front, feet at (100, 200), a block is 50 pixels. */
    private static FigureStage front() {
        FigureStage stage = new FigureStage();
        stage.look(0, 0);
        stage.place(100, 200, 50);
        return stage;
    }

    @Test
    void theFigureLooksAtUsAndStandsOnItsFeet() {
        FigureStage stage = front();
        FigurePose standing = new FigurePose();
        assertThat(stage.partAt(standing, 100, 112)).isEqualTo(HEAD);
        assertThat(stage.partAt(standing, 100, 140)).isEqualTo(BODY);
        assertThat(stage.partAt(standing, 82, 140)).as("its right arm is on our left").isEqualTo(RIGHT_ARM);
        assertThat(stage.partAt(standing, 118, 140)).isEqualTo(LEFT_ARM);
        assertThat(stage.partAt(standing, 95, 195)).isEqualTo(AnimatedPart.RIGHT_LEG);
        assertThat(stage.partAt(standing, 100, 210)).isNull();
        assertThat(stage.partAt(standing, 40, 140)).isNull();
    }

    @Test
    void thePartInFrontIsTaken() {
        FigurePose reaching = posed(new AnimationPose().turn(RIGHT_ARM, new Turn(-90, -30, 0)));
        FigureStage stage = front();
        Vector3f hand = new Vector3f();
        for (Vector3f corner : stage.corners(reaching, RIGHT_ARM)) hand.add(corner.div(8));
        assertThat(stage.partAt(reaching, hand.x, hand.y)).isEqualTo(RIGHT_ARM);
        stage.look(180, 0);
        assertThat(stage.partAt(reaching, 100, 140)).as("from behind the body hides the hand").isEqualTo(BODY);
    }

    @Test
    void aDraggedArmFollowsTheMouseFromEverySide() {
        for (int turn = 0; turn < 360; turn += 45) {
            FigureStage stage = front();
            stage.look(turn, 20);
            AnimationPose pose = new AnimationPose().turn(BODY, new Turn(20, 30, 0))
                    .turn(RIGHT_ARM, new Turn(-50, 0, 30));
            Vector3f joint = stage.joint(posed(pose), RIGHT_ARM);
            Vector3f before = hand(stage, posed(pose));
            AnimationPose after = pose.copy();
            after.turn(RIGHT_ARM, FigurePose.turned(pose, RIGHT_ARM, stage.turnInModel(40), pose.turnOf(RIGHT_ARM)));
            Vector3f now = hand(stage, posed(after));
            assertThat(FigureStage.around(joint, before.x, before.y, now.x, now.y)).as("from " + turn)
                    .isCloseTo(40, within(0.1f));
        }
    }

    private static Vector3f hand(FigureStage stage, FigurePose figure) {
        Vector3f[] corners = stage.corners(figure, RIGHT_ARM);
        Vector3f hand = new Vector3f();
        for (int i = 0; i < 8; i++) if ((i & 2) != 0) hand.add(new Vector3f(corners[i]).div(4));
        // The arm hangs a little beside its joint; what matters is the line through the joint.
        Vector3f shoulder = new Vector3f();
        for (int i = 0; i < 8; i++) if ((i & 2) == 0) shoulder.add(new Vector3f(corners[i]).div(4));
        return hand.sub(shoulder).add(stage.joint(figure, RIGHT_ARM));
    }

    @Test
    void movingFollowsTheMouse() {
        FigureStage stage = front();
        Turn up = stage.moveInModel(0, -50);
        assertThat(up.y()).isCloseTo(16, within(0.01f));
        Turn left = stage.moveInModel(50, 0);
        assertThat(left.x()).as("its left is on our right").isCloseTo(16, within(0.01f));
        assertThat(left.z()).isCloseTo(0, within(0.01f));
    }
}
