package com.storynpcs.editor.world;

import com.storynpcs.creator.scene.CameraPath;
import com.storynpcs.creator.scene.CameraShot;
import com.storynpcs.creator.scene.SceneCamera;
import com.storynpcs.creator.scene.SceneStep;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.FormException;
import com.storynpcs.editor.form.FormField.Kind;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormText;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/** The shots of a scene's camera. The author stands where the camera should be, looks, and presses a button. */
final class SceneCameraRows {

    private static final String SHOT = "world.scene.shot";
    private static final int CLOSED = -1;
    private static final double PAUSE_BEFORE_NEXT = 4;

    private final SceneForm form;
    private final SceneCamera camera;
    private final WorldForm.Whereabouts here;
    /** The shot that is open for editing; its number changes when its time does. */
    private int open = CLOSED;

    SceneCameraRows(SceneForm form, SceneCamera camera, WorldForm.Whereabouts here) {
        this.form = form;
        this.camera = camera;
        this.here = here;
    }

    List<FormField> build() { return new Shots().build(); }

    /** What keeps it from being saved, or null. */
    FormText problem() {
        List<CameraShot> shots = camera.getShots();
        for (int i = 0; i < shots.size(); i++) {
            if (i > 0 && shots.get(i).atSeconds() == shots.get(i - 1).atSeconds()) {
                return FormText.of("world.scene.error.shots_same", WorldForm.Rows.plain(shots.get(i).atSeconds()));
            }
        }
        return camera.getSeconds() > 0 && !shots.isEmpty() && shots.get(shots.size() - 1).atSeconds() >= camera.getSeconds()
                ? FormText.of("world.scene.error.shot_late", WorldForm.Rows.plain(camera.getSeconds())) : null;
    }

    static CameraShot view(CameraShot shot, CameraPath.Pose view) {
        return shot.from(rounded(view.x(), 100), rounded(view.y(), 100), rounded(view.z(), 100),
                (float) rounded(view.yaw(), 10), (float) rounded(view.pitch(), 10));
    }

    private static double rounded(double value, int parts) { return Math.round(value * parts) / (double) parts; }

    private void set(int at, CameraShot shot) {
        List<CameraShot> shots = new ArrayList<>(camera.getShots());
        shots.set(at, shot);
        put(shots, shot);
    }

    /** They sort themselves by time, and the edited one stays open. */
    private void put(List<CameraShot> shots, CameraShot edited) {
        camera.setShots(shots);
        List<CameraShot> sorted = camera.getShots();
        open = CLOSED;
        for (int i = 0; i < sorted.size(); i++) if (sorted.get(i) == edited) open = i;
    }

    private final class Shots extends WorldForm.Rows {

        Shots() { super(form); }

        List<FormField> build() {
            hinted(header("world.scene.header.camera"));
            List<CameraShot> shots = camera.getShots();
            for (int i = 0; i < shots.size(); i++) {
                int at = i;
                add(SHOT + "." + i, Kind.ENTRY).label(line(shots.get(i)))
                        .bind(() -> String.valueOf(open == at), value -> {}).run(() -> {
                            open = open == at ? CLOSED : at;
                            form.forget(SHOT);
                        }).remove(() -> remove(at));
                if (i == open) shot(SHOT + "." + i, i);
            }
            if (shots.size() < SceneCamera.MAX_SHOTS) hinted(add("world.scene.shot.add", Kind.ACTION)).run(this::addShot);
            if (!shots.isEmpty()) settings();
            return rows();
        }

        private FormText line(CameraShot shot) {
            String place = plain(shot.x()) + " " + plain(shot.y()) + " " + plain(shot.z());
            return FormText.of("world.scene.shot.line." + lower(shot.move()), plain(shot.atSeconds()), place);
        }

        private void addShot() {
            List<CameraShot> shots = new ArrayList<>(camera.getShots());
            double at = shots.isEmpty() ? 0 : Math.min(shots.get(shots.size() - 1).atSeconds() + PAUSE_BEFORE_NEXT, SceneCamera.MAX_SECONDS);
            CameraShot shot = view(new CameraShot(at, 0, 0, 0, 0, 0, "", shots.isEmpty() ? CameraShot.Move.CUT : CameraShot.Move.SMOOTH, ""),
                    here.view());
            shots.add(shot);
            put(shots, shot);
            form.forget(SHOT);
        }

        private void remove(int at) {
            List<CameraShot> shots = new ArrayList<>(camera.getShots());
            shots.remove(at);
            camera.setShots(shots);
            open = open == at ? CLOSED : open > at ? open - 1 : open;
            form.forget(SHOT);
        }

        /** The row must know its shot by its number now: a new time can have changed that. */
        private void change(UnaryOperator<CameraShot> change) {
            if (open != CLOSED) set(open, change.apply(camera.getShots().get(open)));
        }

        private CameraShot get() { return camera.getShots().get(open); }

        private void shot(String id, int at) {
            decimal(id + ".time", 0, SceneCamera.MAX_SECONDS, () -> camera.getShots().get(at).atSeconds(), value -> {
                List<CameraShot> shots = new ArrayList<>(camera.getShots());
                shots.set(at, shots.get(at).at(value));
                put(shots, shots.get(at));
                if (open != at) form.forget(SHOT);
            }).label(FormText.of("world.scene.time")).hint(FormText.of("world.scene.time.hint")).unit("seconds");
            choice(id + ".move", "camera_move", CameraShot.Move.values(), () -> get().move(), value -> change(shot -> shot.moving(value)))
                    .label(FormText.of("world.scene.shot.move")).hint(FormText.of("world.scene.shot.move.hint"));
            text(id + ".place", 64, () -> plain(get().x()) + " " + plain(get().y()) + " " + plain(get().z()), value -> {
                Spot spot = parsePlace(value, null);
                change(shot -> shot.from(spot.x(), spot.y(), spot.z(), shot.yaw(), shot.pitch()));
            }).required().label(FormText.of("world.scene.shot.place")).hint(FormText.of("world.scene.shot.place.hint"))
                    .side(FormText.of("world.here"), FormText.of("world.scene.shot.here.hint"), () -> {
                        change(shot -> view(shot, here.view()));
                        form.forget(SHOT);
                    });
            text(id + ".direction", 32, () -> plain(get().yaw()) + " " + plain(get().pitch()), this::turn).required()
                    .label(FormText.of("world.scene.shot.direction")).hint(FormText.of("world.scene.shot.direction.hint"));
            pick(id + ".look", Source.SOMEBODY, () -> get().lookAt(), value -> change(shot -> {
                CameraShot changed = shot.lookingAt(value);
                if (changed.problem() != null) throw new FormException(FormText.of("error.id"));
                return changed;
            })).label(FormText.of("world.scene.shot.look")).hint(FormText.of("world.scene.shot.look.hint"))
                    .whenEmpty(FormText.of("world.scene.shot.look.empty"));
            text(id + ".text", CameraShot.MAX_TEXT, () -> get().text(), value -> change(shot -> shot.saying(value.trim())))
                    .label(FormText.of("world.scene.shot.text")).hint(FormText.of("world.scene.shot.text.hint"));
        }

        private void turn(String value) {
            String[] parts = value.trim().split("[\\s,;]+");
            if (parts.length != 2) throw new FormException(FormText.of("world.scene.error.direction"));
            float yaw = number(parts[0], -360, 360, false).floatValue(), pitch = number(parts[1], -90, 90, false).floatValue();
            change(shot -> shot.from(shot.x(), shot.y(), shot.z(), yaw, pitch));
        }

        private void settings() {
            hinted(choice("world.scene.camera.watchers", "camera_watchers", SceneCamera.Watchers.values(),
                    camera::getWatchers, camera::setWatchers)).listed();
            advanced = true;
            hinted(whole("world.scene.camera.radius", 1, SceneCamera.MAX_RADIUS, camera::getRadius, camera::setRadius)).unit("blocks");
            hinted(decimal("world.scene.camera.seconds", 0, SceneCamera.MAX_SECONDS, camera::getSeconds, camera::setSeconds)).unit("seconds");
            hinted(toggle("world.scene.camera.skippable", camera::isSkippable, camera::setSkippable));
            hinted(toggle("world.scene.camera.bars", camera::isBars, camera::setBars));
            hinted(toggle("world.scene.camera.fade", camera::isFade, camera::setFade));
        }
    }
}
