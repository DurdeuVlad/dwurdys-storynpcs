package com.storynpcs.domain.animation;

import java.util.List;

/** Works out how an animation holds the figure at a given time. */
public final class AnimationSampler {

    /** Ticks to go from one animation to the next, or back to the natural movement. */
    public static final int CHANGE_TICKS = 5;

    private AnimationSampler() {}

    /**
     * @param ticks    time since the start
     * @param playback what to do after the last pose; an animation can be made to go on or to stop
     */
    public static void sample(NpcAnimation animation, double ticks, Playback playback, AnimationFrame out) {
        List<AnimationPose> poses = animation.getPoses();
        out.clear();
        if (poses.isEmpty()) return;
        double time = Math.max(0, ticks);
        AnimationPose first = poses.get(0);
        if (time < first.getTicks()) {
            pose(animation, first, first, 1, first.getPace().at((float) (time / first.getTicks())), out);
            return;
        }
        int length = animation.length();
        if (time >= length) {
            if (playback != Playback.REPEAT) {
                AnimationPose last = poses.get(poses.size() - 1);
                float left = playback == Playback.STAY ? 1
                        : 1 - Pace.SMOOTH.at((float) ((time - length) / CHANGE_TICKS));
                pose(animation, last, last, 1, left, out);
                return;
            }
            time %= length;
        }
        AnimationPose before = poses.get(poses.size() - 1);
        for (AnimationPose pose : poses) {
            if (time < pose.getTicks()) {
                pose(animation, before, pose, pose.getPace().at((float) (time / pose.getTicks())), 1, out);
                return;
            }
            time -= pose.getTicks();
            if (time < pose.getHold()) break;
            time -= pose.getHold();
            before = pose;
        }
        // Either the loop stopped at a pose that is being held, or rounding ended just behind the last one.
        AnimationPose held = poses.get(poseAt(animation, Math.max(0, ticks) % length));
        pose(animation, held, held, 1, 1, out);
    }

    /** One pose by itself, as an editor shows it. */
    public static void still(NpcAnimation animation, int pose, AnimationFrame out) {
        out.clear();
        if (pose < 0 || pose >= animation.getPoses().size()) return;
        AnimationPose shown = animation.getPoses().get(pose);
        pose(animation, shown, shown, 1, 1, out);
    }

    /** The pose that the figure is in or moving into, {@code ticks} after the start of a round. */
    public static int poseAt(NpcAnimation animation, double ticks) {
        List<AnimationPose> poses = animation.getPoses();
        double end = 0;
        for (int i = 0; i < poses.size(); i++) {
            end += poses.get(i).getTicks() + poses.get(i).getHold();
            if (ticks < end) return i;
        }
        return Math.max(0, poses.size() - 1);
    }

    /** Whether an animation that is played once has also come back to the natural movement. */
    public static boolean isOver(NpcAnimation animation, double ticks) {
        return ticks >= animation.length() + CHANGE_TICKS;
    }

    private static void pose(NpcAnimation animation, AnimationPose from, AnimationPose to, float t, float weight,
                             AnimationFrame out) {
        for (AnimatedPart part : AnimatedPart.values()) {
            if (!animation.uses(part)) continue;
            int at = part.ordinal();
            out.weight[at] = weight;
            Turn before = from.turnOf(part);
            Turn after = to.turnOf(part);
            for (int axis = 0; axis < 3; axis++) {
                out.turn[at][axis] = before.get(axis) + (after.get(axis) - before.get(axis)) * t;
            }
        }
        Turn before = from.getMove() == null ? Turn.NONE : from.getMove();
        Turn after = to.getMove() == null ? Turn.NONE : to.getMove();
        for (int axis = 0; axis < 3; axis++) {
            out.move[axis] = before.get(axis) + (after.get(axis) - before.get(axis)) * t;
        }
    }
}
