package com.storynpcs.editor.animation;

import com.storynpcs.domain.animation.AnimatedPart;
import com.storynpcs.domain.animation.AnimationPose;
import com.storynpcs.domain.animation.NpcAnimation;
import com.storynpcs.domain.animation.NpcAnimationSerde;
import com.storynpcs.domain.animation.Pace;
import com.storynpcs.domain.animation.Playback;
import com.storynpcs.domain.animation.Turn;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.editor.PayloadBoundRequestId;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** One animation being edited: the chosen pose, every change with undo, and saving. */
public final class AnimatorSession {

    private static final int MAX_UNDO = 100;

    /** One save on its way to the server; an empty {@code json} deletes. */
    public record Submission(String id, String json, long expectedRevision, UUID requestId) {}

    private record Step(NpcAnimation animation, int pose) {}

    private NpcAnimation animation;
    private int pose;
    private AnimationPose copied;
    private final Deque<Step> undo = new ArrayDeque<>();
    private final Deque<Step> redo = new ArrayDeque<>();
    /** Changes of the same kind in a row, such as one drag of a slider, are undone together. */
    private String lastChange;

    private final PayloadBoundRequestId requestIds = new PayloadBoundRequestId();
    private String savedJson;
    private String submittedJson;
    private long revision;
    /** Not on the server yet, so the id still follows from the name. */
    private boolean isNew;

    private AnimatorSession(NpcAnimation animation, long revision, boolean isNew) {
        this.animation = animation;
        this.revision = revision;
        this.isNew = isNew;
        this.savedJson = json();
    }

    public static AnimatorSession edit(NpcAnimation animation, long revision) {
        return new AnimatorSession(animation.copy(), revision, false);
    }

    /** A new animation that starts out like another one, or with a figure that just stands when that is null. */
    public static AnimatorSession create(String namespace, String name, NpcAnimation like) {
        NpcAnimation animation = like != null ? like.copy() : new NpcAnimation(null, "", Playback.REPEAT)
                .add(new AnimationPose());
        animation.setId(NamespacedId.of(namespace, "animation"));
        animation.setName(name);
        return new AnimatorSession(animation, 0, true);
    }

    // ---- what there is ----

    public NpcAnimation animation() { return animation; }
    public int poseIndex() { return pose; }
    public AnimationPose pose() { return animation.getPoses().get(pose); }
    public boolean isNew() { return isNew; }
    public boolean canUndo() { return !undo.isEmpty(); }
    public boolean canRedo() { return !redo.isEmpty(); }
    public boolean canAddPose() { return animation.getPoses().size() < NpcAnimation.MAX_POSES; }
    public boolean canDeletePose() { return animation.getPoses().size() > 1; }

    // ---- choosing ----

    public void selectPose(int index) {
        pose = Math.max(0, Math.min(animation.getPoses().size() - 1, index));
        settle();
    }

    /** The next change is undone by itself, even when it is like the last one. */
    public void settle() { lastChange = null; }

    // ---- changing ----

    public void rename(String name) { change("name", () -> animation.setName(name)); }

    public void setPlayback(Playback playback) { change(null, () -> animation.setPlayback(playback)); }

    public void turn(AnimatedPart part, Turn turn) {
        change("turn." + part, () -> pose().turn(part, rounded(turn, NpcAnimation.MAX_DEGREES)));
    }

    public void move(Turn move) {
        change("move", () -> pose().setMove(rounded(move, NpcAnimation.MAX_MOVE)));
    }

    /** The part moves by itself again, in the whole animation: it cannot do so in single poses. */
    public void release(AnimatedPart part) {
        change(null, () -> {
            for (AnimationPose one : animation.getPoses()) {
                one.release(part);
                if (part == AnimatedPart.WHOLE) one.setMove(null);
            }
        });
    }

    public void mirror() { change(null, () -> pose().mirror()); }

    public void setTicks(int ticks) {
        change("ticks", () -> pose().setTicks(Math.max(0, Math.min(NpcAnimation.MAX_TICKS, ticks))));
    }

    public void setHold(int hold) {
        change("hold", () -> pose().setHold(Math.max(0, Math.min(NpcAnimation.MAX_HOLD, hold))));
    }

    public void setPace(Pace pace) { change(null, () -> pose().setPace(pace)); }

    /** Adds a pose behind the chosen one that starts out like it, and chooses it. */
    public void addPose() { insert(pose().copy()); }

    public void copyPose() { copied = pose().copy(); }

    public void pastePose() {
        if (copied != null) insert(copied.copy());
    }

    private void insert(AnimationPose added) {
        if (!canAddPose()) return;
        change(null, () -> {
            changePoses(poses -> poses.add(pose + 1, added));
            pose++;
        });
    }

    public void deletePose() {
        if (!canDeletePose()) return;
        change(null, () -> {
            changePoses(poses -> poses.remove(pose));
            pose = Math.min(pose, animation.getPoses().size() - 1);
        });
    }

    /** Moves the chosen pose to another place in the row. */
    public void placePose(int to) {
        int place = Math.max(0, Math.min(animation.getPoses().size() - 1, to));
        if (place == pose) return;
        change("place", () -> {
            changePoses(poses -> poses.add(place, poses.remove(pose)));
            pose = place;
        });
    }

    private void changePoses(Consumer<List<AnimationPose>> change) {
        List<AnimationPose> poses = new ArrayList<>(animation.getPoses());
        change.accept(poses);
        animation.setPoses(poses);
    }

    private static Turn rounded(Turn turn, float limit) {
        return new Turn(rounded(turn.x(), limit), rounded(turn.y(), limit), rounded(turn.z(), limit));
    }

    private static float rounded(float value, float limit) {
        return Math.max(-limit, Math.min(limit, Math.round(value)));
    }

    // ---- undo ----

    /** @param kind changes of one kind in a row are one step; null is always a step of its own */
    private void change(String kind, Runnable change) {
        Step before = new Step(animation.copy(), pose);
        String old = json();
        change.run();
        if (old.equals(json())) return;
        if (kind == null || !kind.equals(lastChange)) {
            undo.push(before);
            if (undo.size() > MAX_UNDO) undo.removeLast();
        }
        lastChange = kind;
        redo.clear();
    }

    public void undo() { step(undo, redo); }

    public void redo() { step(redo, undo); }

    private void step(Deque<Step> from, Deque<Step> to) {
        if (from.isEmpty()) return;
        to.push(new Step(animation.copy(), pose));
        Step step = from.pop();
        NamespacedId id = animation.getId(); // undo changes the animation, never which file it is
        animation = step.animation();
        animation.setId(id);
        pose = step.pose();
        settle();
    }

    // ---- saving ----

    public boolean isDirty() { return !json().equals(savedJson); }

    public boolean isSaving() { return submittedJson != null; }

    /** @param taken ids that a new animation must not get */
    public Submission submit(Predicate<NamespacedId> taken) {
        if (isNew) animation.setId(freeId(animation.getId().getNamespace(), animation.getName(), taken));
        submittedJson = json();
        return new Submission(animation.getId().toString(), submittedJson, revision,
                requestIds.forPayload(submittedJson));
    }

    public Submission submitDelete() {
        submittedJson = "";
        return new Submission(animation.getId().toString(), "", revision,
                requestIds.forPayload("delete " + animation.getId()));
    }

    public enum Outcome { SAVED, DELETED, REJECTED,
        /** The answer to an earlier save, or to somebody else. */
        NOT_OURS }

    public Outcome onResult(UUID requestId, boolean success, long revision) {
        if (!requestIds.matchesCurrent(requestId)) return Outcome.NOT_OURS;
        requestIds.acknowledge(requestId);
        this.revision = Math.max(0L, revision);
        String submitted = submittedJson;
        submittedJson = null;
        if (!success) return Outcome.REJECTED;
        if (submitted.isEmpty()) return Outcome.DELETED;
        savedJson = submitted;
        isNew = false;
        return Outcome.SAVED;
    }

    private String json() { return NpcAnimationSerde.toJson(animation); }

    /** "Drink Tea!" becomes drink_tea, or drink_tea_2 when there is one already. */
    static NamespacedId freeId(String namespace, String name, Predicate<NamespacedId> taken) {
        String plain = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        String base = plain.isEmpty() ? "animation" : plain;
        NamespacedId id = NamespacedId.of(namespace, base);
        for (int i = 2; taken.test(id); i++) id = NamespacedId.of(namespace, base + "_" + i);
        return id;
    }
}
