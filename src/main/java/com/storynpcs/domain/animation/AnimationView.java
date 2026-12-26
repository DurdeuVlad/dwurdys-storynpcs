package com.storynpcs.domain.animation;

import java.util.Objects;

/** What one NPC shows on this client: its animation, and the way over from the one before. */
public final class AnimationView {

    /** After this many ticks out of sight, an NPC no longer has a movement to come from. */
    private static final int FORGOTTEN_AFTER = 20;

    /**
     * @param key   changes when the animation is to start anew
     * @param start game time of the start
     */
    public record Playing(String key, NpcAnimation animation, double start, Playback playback) {}

    private final AnimationFrame shown = new AnimationFrame();
    private final AnimationFrame from = new AnimationFrame();
    private final AnimationFrame target = new AnimationFrame();
    private String key;
    private double changedAt;
    private double lastShownAt = Double.NEGATIVE_INFINITY;

    /**
     * @param playing null for the natural movement
     * @return how the figure is held {@code now}; good until the next call
     */
    public AnimationFrame at(Playing playing, double now) {
        String wanted = playing == null ? null : playing.key();
        if (!Objects.equals(wanted, key)) {
            key = wanted;
            changedAt = now;
            from.set(shown);
        }
        if (now < lastShownAt || now - lastShownAt > FORGOTTEN_AFTER) from.clear();
        lastShownAt = now;

        double since = now - changedAt;
        if (playing == null) {
            target.clear();
        } else {
            double time = now - playing.start();
            AnimationSampler.sample(playing.animation(), time, playing.playback(), target);
            var poses = playing.animation().getPoses();
            if (!from.isNatural() && !poses.isEmpty() && time >= 0 && time < poses.get(0).getTicks()) {
                // Straight from the old movement into the first pose, without standing up in between.
                AnimationSampler.still(playing.animation(), 0, target);
                shown.blend(from, target, poses.get(0).getPace().at((float) (time / poses.get(0).getTicks())));
                return shown;
            }
            if (playing.start() >= changedAt && poses.size() > 0 && poses.get(0).getTicks() > 0) {
                from.clear(); // the first pose has been reached, and with it the way over is done
            }
        }
        if (from.isNatural() && playing != null && playing.start() >= changedAt - 1 || since >= AnimationSampler.CHANGE_TICKS) {
            from.clear();
            shown.set(target);
        } else {
            shown.blend(from, target, Pace.SMOOTH.at((float) (since / AnimationSampler.CHANGE_TICKS)));
        }
        return shown;
    }
}
