package com.storynpcs.creator.scene;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.storynpcs.creator.scene.CameraShot.Move;
import com.storynpcs.domain.common.NamespacedId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class SceneCameraTest {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    private static CameraShot shot(double at, double x, float yaw, Move move) {
        return new CameraShot(at, x, 64, 0, yaw, 0, "", move, "");
    }

    private static CameraPath.Pose at(double seconds, CameraShot... shots) {
        return new CameraPath(List.of(shots)).at(seconds, who -> null);
    }

    // ---- the way of the camera ----

    @Test
    @DisplayName("A cut jumps, a line moves at one speed, and before the first and after the last shot it stands")
    void moves() {
        CameraShot[] cut = {shot(0, 0, 0, Move.CUT), shot(4, 10, 90, Move.CUT)};
        assertThat(at(3.99, cut).x()).isZero();
        assertThat(at(4, cut).x()).isEqualTo(10);
        CameraShot[] line = {shot(1, 0, 0, Move.CUT), shot(5, 8, 40, Move.LINEAR)};
        assertThat(at(0, line).x()).isZero();
        assertThat(at(2, line).x()).isEqualTo(2);
        assertThat(at(2, line).yaw()).isEqualTo(10);
        assertThat(at(99, line)).isEqualTo(new CameraPath.Pose(8, 64, 0, 40, 0));
    }

    @Test
    @DisplayName("A gentle flight starts and stops slowly, goes through every shot and never swings past one")
    void smooth() {
        CameraShot[] shots = {shot(0, 0, 0, Move.CUT), shot(2, 10, 0, Move.SMOOTH), shot(4, 20, 0, Move.SMOOTH), shot(6, 5, 0, Move.SMOOTH)};
        assertThat(at(0.1, shots).x()).isLessThan(0.1);
        assertThat(at(2, shots).x()).isEqualTo(10);
        assertThat(at(4, shots).x()).isEqualTo(20);
        double fastest = 0, before = 0;
        for (double time = 0; time <= 6; time += 0.05) {
            double x = at(time, shots).x();
            assertThat(x).isBetween(0.0, 20.0);
            fastest = Math.max(fastest, Math.abs(x - before));
            before = x;
        }
        assertThat(fastest).as("no jump between two pictures").isLessThan(0.8);
        assertThat(at(2.05, shots).x() - at(1.95, shots).x()).as("it does not stop at a shot in between").isGreaterThan(0.4);
    }

    @Test
    @DisplayName("It turns the shorter way round, also over the south")
    void turns() {
        CameraShot[] shots = {shot(0, 0, 170, Move.CUT), shot(2, 0, -170, Move.LINEAR)};
        assertThat(at(1, shots).yaw()).isEqualTo(180);
        CameraShot[] more = {shot(0, 0, -170, Move.CUT), shot(2, 0, 170, Move.LINEAR)};
        assertThat(at(1, more).yaw()).isEqualTo(-180);
    }

    @Test
    @DisplayName("It looks at whoever it follows, and straight ahead when they are not there")
    void follows() {
        CameraShot follows = new CameraShot(0, 0, 64, 0, 33, 5, "mypack:mara", Move.CUT, "");
        CameraPath path = new CameraPath(List.of(follows));
        var pose = path.at(0, who -> who.equals("mypack:mara") ? new CameraPath.Point(-10, 74, 0) : null);
        assertThat(pose.yaw()).isCloseTo(90, within(0.01F));
        assertThat(pose.pitch()).isCloseTo(-45, within(0.01F));
        assertThat(path.at(0, who -> null).yaw()).isEqualTo(33);
    }

    @Test
    @DisplayName("A text stays until the next one, and a dash ends it")
    void texts() {
        CameraPath path = new CameraPath(List.of(shot(0, 0, 0, Move.CUT), shot(1, 0, 0, Move.CUT).saying("Long ago"),
                shot(2, 0, 0, Move.CUT), shot(3, 0, 0, Move.CUT).saying("-")));
        assertThat(path.textAt(0.5)).isEmpty();
        assertThat(path.textAt(2.5)).isEqualTo("Long ago");
        assertThat(path.textAt(3)).isEmpty();
    }

    // ---- the file ----

    private static SceneDefinition scene(CameraShot... shots) {
        SceneDefinition scene = new SceneDefinition();
        scene.setId(NamespacedId.of("mypack:arrival"));
        scene.getCamera().setShots(List.of(shots));
        return scene;
    }

    @Test
    @DisplayName("A scene without a camera has nothing about it in its file; one with only a camera is a scene too")
    void file() throws IOException {
        SceneDefinition plain = new SceneDefinition();
        assertThat(YAML.writeValueAsString(plain)).doesNotContain("camera");
        SceneDefinition scene = scene(shot(0, 1, 90, Move.CUT));
        scene.getCamera().setWatchers(SceneCamera.Watchers.PARTY);
        assertThat(scene.validate().hasErrors()).isFalse();
        SceneDefinition read = YAML.readValue(YAML.writeValueAsString(scene), SceneDefinition.class);
        assertThat(read.getCamera().toString()).isEqualTo(scene.getCamera().toString());
        assertThat(YAML.readValue("{id: 'a:b', camera: {watchers: starter, shots: [{atSeconds: 2, x: 1, y: 2, z: 3, move: cut}, {x: 0, y: 2, z: 3}]}}",
                SceneDefinition.class).getCamera().getShots()).as("in the order of time")
                .extracting(CameraShot::atSeconds).containsExactly(0.0, 2.0);
    }

    @Test
    @DisplayName("Without another end, the camera lets go three seconds after the last shot")
    void length() {
        SceneCamera camera = scene(shot(0, 0, 0, Move.CUT), shot(7, 0, 0, Move.CUT)).getCamera();
        assertThat(camera.length()).isEqualTo(10);
        camera.setSeconds(8);
        assertThat(camera.length()).isEqualTo(8);
    }

    @Test
    @DisplayName("Shots at the same second, after the end, or of nobody are refused")
    void mistakes() {
        assertThat(scene(shot(1, 0, 0, Move.CUT), shot(1, 5, 0, Move.CUT)).validate().hasErrors()).isTrue();
        SceneDefinition late = scene(shot(0, 0, 0, Move.CUT), shot(9, 0, 0, Move.CUT));
        late.getCamera().setSeconds(5);
        assertThat(late.validate().hasErrors()).isTrue();
        assertThat(scene(shot(0, 0, 0, Move.CUT).lookingAt("mara")).validate().hasErrors()).isTrue();
        assertThat(scene(shot(0, 0, 0, Move.CUT).lookingAt("player")).validate().hasErrors()).isFalse();
        assertThat(scene(shot(0, Double.NaN, 0, Move.CUT)).validate().hasErrors()).isTrue();
        assertThat(scene(shot(0, 0, 0, Move.CUT).from(0, 0, 0, 0, 91)).validate().hasErrors()).isTrue();
        assertThat(scene(shot(SceneCamera.MAX_SECONDS + 1, 0, 0, Move.CUT)).validate().hasErrors()).isTrue();
    }
}
