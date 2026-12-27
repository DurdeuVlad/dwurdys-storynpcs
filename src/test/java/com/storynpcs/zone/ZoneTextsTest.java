package com.storynpcs.zone;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Names and positions change in place: comments and the order of the lines stay as the owner wrote them. */
class ZoneTextsTest {

    /** A zone of 10 x 20 blocks at 100, 64, 200, turned once clockwise: x becomes 20 - z, z becomes x. */
    private static final ZoneFrame TURNED = new ZoneFrame(new BlockPos(100, 64, 200), 1, 10, 5, 20);
    private static final String HERE = "minecraft:the_nether";

    @Test
    void waypointsMoveAndCommentsStay() throws IOException {
        String text = """
                # The guard \uD83D\uDE00 walks
                id: "a:guard"
                ai:
                  waypointPath:
                    mode: "LOOP"   # and again
                    waypoints:
                      - { x: 1.5, y: 4, z: 2.5, waitTicks: 40 }  # gate
                      - { z: 0, y: 4, x: 3 }
                      - x: 0
                        y: 1
                        z: 20
                """;
        assertThat(ZoneTexts.move("npcs", text, TURNED, HERE)).isEqualTo("""
                # The guard \uD83D\uDE00 walks
                id: "a:guard"
                ai:
                  waypointPath:
                    mode: "LOOP"   # and again
                    waypoints:
                      - { x: 117.5, y: 68, z: 201.5, waitTicks: 40 }  # gate
                      - { z: 203, y: 68, x: 120 }
                      - x: 100
                        y: 65
                        z: 200
                """);
    }

    @Test
    void placesOfADailyRoutineMove() throws IOException {
        assertThat(ZoneTexts.move("npcs", """
                id: "a:baker"
                routine:
                  steps:
                    - { at: "08:00", do: "WORK" }
                    - at: "18:00"
                      do: "SIT"
                      place: { x: 1.5, y: 1, z: 2.5, yaw: 180 }  # tavern
                    - at: "20:00"
                      do: "PATROL"
                      path: { waypoints: [ { x: 0, y: 1, z: 20 } ] }
                """, TURNED, HERE)).isEqualTo("""
                id: "a:baker"
                routine:
                  steps:
                    - { at: "08:00", do: "WORK" }
                    - at: "18:00"
                      do: "SIT"
                      place: { x: 117.5, y: 65, z: 201.5, yaw: -90 }  # tavern
                    - at: "20:00"
                      do: "PATROL"
                      path: { waypoints: [ { x: 100, y: 65, z: 200 } ] }
                """);
    }

    @Test
    void travelPlaceMovesAndLooksTheOtherWay() throws IOException {
        assertThat(ZoneTexts.move("transports", """
                id: "a:inn"
                dimensionId: "minecraft:overworld"
                x: 1.5
                y: 1
                z: 2.5
                """, TURNED, HERE)).isEqualTo("""
                id: "a:inn"
                dimensionId: "minecraft:the_nether"
                x: 117.5
                y: 65
                z: 201.5
                yaw: 90
                """);
        assertThat(ZoneTexts.move("transports", "{\"x\": 1.5, \"y\": 1, \"z\": 2.5, \"yaw\": 180}", TURNED, HERE))
                .isEqualTo("{\"x\": 117.5, \"y\": 65, \"z\": 201.5, \"yaw\": -90}");
    }

    @Test
    void regionsMoveAndStayFromBottomToTop() throws IOException {
        assertThat(ZoneTexts.move("regions", """
                name: Mill
                areas:
                - x1: 1
                  y1: -2032
                  z1: 2
                  x2: 3
                  y2: 2031
                  z2: 4
                - {x1: 1, y1: 0, z1: 2, x2: 3, y2: 5, z2: 4}
                """, TURNED, HERE)).isEqualTo("""
                name: Mill
                dimension: "minecraft:the_nether"
                areas:
                - x1: 117
                  y1: -2032
                  z1: 201
                  x2: 115
                  y2: 2031
                  z2: 203
                - {x1: 117, y1: 64, z1: 201, x2: 115, y2: 69, z2: 203}
                """);
    }

    @Test
    void eventsMoveWithTheirWaysAndEnemies() throws IOException {
        assertThat(ZoneTexts.move("events", """
                name: Caravan # the wool one
                place:
                  at: {x: 1, y: 0, z: 2}
                  radius: 20
                stages:
                - goal: ESCORT
                  route:
                  - {x: 1, y: 0, z: 2}
                  - {x: 3, y: 5, z: 4}
                  enemies:
                  - id: minecraft:zombie
                    at: {x: 1, y: 0, z: 2}
                """, TURNED, HERE)).isEqualTo("""
                name: Caravan # the wool one
                place:
                  dimension: "minecraft:the_nether"
                  at: {x: 118, y: 64, z: 201}
                  radius: 20
                stages:
                - goal: ESCORT
                  route:
                  - {x: 118, y: 64, z: 201}
                  - {x: 116, y: 69, z: 203}
                  enemies:
                  - id: minecraft:zombie
                    at: {x: 118, y: 64, z: 201}
                """);
        assertThat(ZoneTexts.move("events", "place: {at: {x: 1, y: 0, z: 2}}", TURNED, HERE))
                .isEqualTo("place: {dimension: \"minecraft:the_nether\", at: {x: 118, y: 64, z: 201}}");
        assertThat(ZoneTexts.move("events", "place: {region: storynpcs:mill}", TURNED, HERE))
                .isEqualTo("place: {region: storynpcs:mill}");
    }

    @Test
    void questTargetsMoveOnlyWhereTheyArePlaces() throws IOException {
        assertThat(ZoneTexts.move("quests", """
                objectives:
                  - { type: "VISIT_LOCATION", target: "1.5,1,2.5,6" }
                  - { type: "VISIT_LOCATION", target: "place:mill" }
                  - { type: "KILL_ENTITY", target: "a:mouse", guide: "minecraft:overworld@1.5,1,2.5" }
                """, TURNED, HERE))
                .contains("target: \"minecraft:the_nether@117.5,65,201.5,6\"")
                .contains("target: \"place:mill\"")
                .contains("target: \"a:mouse\", guide: \"minecraft:the_nether@117.5,65,201.5,");
    }

    @Test
    void boardTasksAndEscortsMoveToo() throws IOException {
        assertThat(ZoneTexts.move("boards", """
                name: Notices
                tasks:
                  - key: walk
                    step: { type: ESCORT_NPC, target: "a:mouse", destination: "1.5,1,2.5,6" }
                  - key: look
                    step: { type: VISIT_LOCATION, target: "1.5,1,2.5,6" }
                    otherTargets: [ "biome:minecraft:plains", "1.5,1,2.5,3" ]
                """, TURNED, HERE)).isEqualTo("""
                name: Notices
                tasks:
                  - key: walk
                    step: { type: ESCORT_NPC, target: "a:mouse", destination: "minecraft:the_nether@117.5,65,201.5,6" }
                  - key: look
                    step: { type: VISIT_LOCATION, target: "minecraft:the_nether@117.5,65,201.5,6" }
                    otherTargets: [ "biome:minecraft:plains", "minecraft:the_nether@117.5,65,201.5,3" ]
                """);
    }

    @Test
    void scenesWalkAndLookInTheNewDirection() throws IOException {
        assertThat(ZoneTexts.move("scenes", """
                steps:
                  - { do: WALK, value: "1 1 2" }
                  - { do: WALK, value: "~3 ~ ~" }
                  - { do: LOOK, value: "90" }
                  - { do: SAY, value: "1 1 2" }
                """, TURNED, HERE)).isEqualTo("""
                steps:
                  - { do: WALK, value: "117.5 65 201.5" }
                  - { do: WALK, value: "~0 ~ ~3" }
                  - { do: LOOK, value: "-180" }
                  - { do: SAY, value: "1 1 2" }
                """);
    }

    @Test
    void camerasMoveAndLookInTheNewDirection() throws IOException {
        assertThat(ZoneTexts.move("scenes", """
                camera:
                  radius: 20
                  shots:
                    - { atSeconds: 0, x: 1.5, y: 1, z: 2.5, yaw: 90 }
                    - { x: 1.5, y: 1, z: 2.5, atSeconds: 3 }
                    - atSeconds: 5
                      x: 1.5
                      y: 1
                      z: 2.5
                      move: CUT
                """, TURNED, HERE)).isEqualTo("""
                camera:
                  radius: 20
                  shots:
                    - { atSeconds: 0, x: 117.5, y: 65, z: 201.5, yaw: -180 }
                    - { x: 117.5, y: 65, z: 201.5, yaw: 90, atSeconds: 3 }
                    - atSeconds: 5
                      x: 117.5
                      y: 65
                      z: 201.5
                      yaw: 90
                      move: CUT
                """);
    }

    @Test
    void onlyWholeNamesAreRenamed() {
        assertThat(ZoneTexts.rename("""
                dialogueId: "a:odo"   # a:odo talks
                other: "a:odo_two"
                goes: "npc:a:odo"
                says: "Ask a:odo."
                """, Map.of("a:odo", "b:odo"))).isEqualTo("""
                dialogueId: "b:odo"   # b:odo talks
                other: "a:odo_two"
                goes: "npc:b:odo"
                says: "Ask b:odo."
                """);
    }
}
