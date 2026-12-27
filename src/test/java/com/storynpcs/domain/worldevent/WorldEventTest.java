package com.storynpcs.domain.worldevent;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import com.storynpcs.yaml.YamlDefinitionWriter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorldEventTest {

    private static final NamespacedId ID = NamespacedId.of("storynpcs:raid");
    private static final String RAID = """
            id: storynpcs:raid
            name: Raid
            place: {region: storynpcs:larkhill}
            """;

    private static WorldEvent load(String yaml, ValidationResult result) {
        return new YamlDefinitionLoader(new DefinitionRegistry()).loadEvent(yaml, "events/raid.yaml", result);
    }

    private static String problemOf(String yaml) {
        ValidationResult result = ValidationResult.valid();
        assertThat(load(yaml, result)).isNull();
        return result.formatReport();
    }

    @Test
    @DisplayName("An event with everything in it means the same after it was written and read again")
    void everything() throws IOException {
        String yaml = """
                id: storynpcs:raid
                name: Raid on Larkhill
                color: YELLOW
                place: {region: storynpcs:larkhill, at: {x: 1.5, y: 64, z: -7}, radius: 60, enemyDistance: 30}
                starts:
                - {when: REAL_TIME, at: "20:00", days: [SATURDAY, FRIDAY], chancePercent: 50}
                - {when: GAME_TIME, at: "18:00"}
                - {when: NEAR, blocks: 30, players: 2}
                - {when: EVERY, minutes: 120}
                calendar:
                - {from: "12-20", to: "01-06", name: Winter Feast}
                minPlayers: 2
                conditions:
                - {type: LEVEL, target: PLAYER, operator: ">=", value: "5"}
                cooldownMinutes: 60
                stages:
                - name: At the gate
                  enemies:
                  - {id: storynpcs:bandit, count: 5}
                  - {id: minecraft:vindicator, count: 1, fixed: true, afterSeconds: 20, at: {x: 1, y: 2, z: 3}}
                - {goal: SURVIVE, seconds: 90, pauseSeconds: 10, enemies: [{id: minecraft:zombie, count: 3}]}
                - {goal: HOLD, amount: 45, radius: 8}
                - {goal: GATHER, item: minecraft:pumpkin, amount: 64}
                - goal: ESCORT
                  caravan: [storynpcs:trader, storynpcs:mule]
                  route: [{x: 0, y: 64, z: 0}, {x: 20, y: 64, z: 0}, {x: 40, y: 64, z: 5}]
                  enemies: [{id: storynpcs:bandit, count: 3, atPoint: 2}]
                protect: [storynpcs:elder]
                minutes: 25
                emptySeconds: 120
                lostWhenNobodyCame: false
                growth: {countPercent: 40, healthPercent: 20, damagePercent: 5, maxPlayers: 8}
                maxAlive: 20
                music: minecraft:music.dragon
                started: {text: To arms!, sound: minecraft:event.raid.horn, scene: storynpcs:alarm}
                won: {text: Larkhill is safe., commands: ["time set day"]}
                lost: {text: Larkhill has fallen., next: storynpcs:revenge}
                rewards:
                - {type: EXPERIENCE, target: xp, amount: 100}
                - {type: COMMAND, target: "say %player%", amount: 1}
                bestRewards: [{type: ITEM, target: minecraft:diamond, amount: 2}]
                bestPlayers: 1
                lostRewards: [{type: EXPERIENCE, target: xp, amount: 10}]
                occupation:
                  enemies: [{id: storynpcs:bandit, count: 6}]
                  minutes: 240
                  text: Bandits hold Larkhill.
                  freed: {text: Larkhill is free., commands: ["weather clear"]}
                  rewards: [{type: EXPERIENCE, target: xp, amount: 50}]
                """;
        ValidationResult result = ValidationResult.valid();
        WorldEvent event = load(yaml, result);
        assertThat(result.isValid()).as(result.formatReport()).isTrue();
        assertThat(event.getStarts().get(0).getDays()).containsExactly(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY);
        assertThat(event.getStages()).hasSize(5);
        assertThat(event.getAllCommands()).containsExactlyInAnyOrder("time set day", "weather clear", "say %player%");

        String written = new YamlDefinitionWriter().asText("events", event);
        WorldEvent again = load(written, result);
        assertThat(result.isValid()).as(result.formatReport()).isTrue();
        assertThat(new YamlDefinitionWriter().asText("events", again)).isEqualTo(written);
        assertThat(again.getOccupation().getMinutes()).isEqualTo(240);
        assertThat(again.getStages().get(4).getRoute()).hasSize(3).contains(new EventPoint(40, 64, 5));
        assertThat(new YamlDefinitionWriter().asText("events", WorldEventSerde.copy(event))).isEqualTo(written);
    }

    @Test
    @DisplayName("Says in plain words what an event lacks")
    void lacks() {
        assertThat(problemOf("id: storynpcs:raid\nname: Raid\nstages: [{enemies: [{id: minecraft:zombie}]}]\n"))
                .contains("needs a 'place'");
        assertThat(problemOf(RAID)).contains("at least one entry in 'stages'");
        assertThat(problemOf(RAID + "stages: [{}]\n")).contains("stage 1 has nobody to defeat");
        assertThat(problemOf(RAID + "stages: [{goal: SURVIVE}]\n")).contains("needs 'seconds'");
        assertThat(problemOf(RAID + "stages: [{goal: GATHER}]\n")).contains("needs an 'item'");
        assertThat(problemOf(RAID + "stages: [{goal: ESCORT, caravan: [a:b], route: [{x: 1, y: 2, z: 3}]}]\n"))
                .contains("at least two points");
        assertThat(problemOf(RAID + "stages: [{goal: HOLD}]\nstarts: [{when: REAL_TIME, at: noon}]\n"))
                .contains("start 1 needs a time").contains("noon");
        assertThat(problemOf(RAID + "stages: [{goal: HOLD}]\nwon: {next: storynpcs:raid}\n")).contains("its own 'next'");
        assertThat(problemOf(RAID + "stages: [{goal: HOLD}]\nrewards: [{type: ITEM, amount: 1}]\n")).contains("rewards number 1");
        assertThat(problemOf("id: storynpcs:raid\nname: Raid\nplace: {nearPlayer: true}\nstages: [{goal: HOLD}]\n"
                + "starts: [{when: NEAR}]\n")).contains("start 1 cannot wait for players near");
        assertThat(problemOf(RAID + "stages: [{goal: HOLD}]\noccupation: {}\n")).contains("who holds the place");
        assertThat(problemOf(RAID + "stages: [{goal: HOLD, radius: 500}]\n")).contains("between 1 and 64");
        assertThat(problemOf(RAID + "stages: [{goal: HOLD, wave: 3}]\n")).contains("wave");
    }

    // ---- times ----

    @ParameterizedTest
    @CsvSource({"06:00,0", "12:00,6000", "18:00,12000", "00:00,18000", "5:30,23500"})
    @DisplayName("The clock of the game begins at six in the morning")
    void gameClock(String at, int tick) {
        EventStart start = new EventStart();
        start.setAt(at);
        assertThat(start.getGameTick()).isEqualTo(tick);
    }

    @Test
    @DisplayName("A time of the game comes once a day, also right at midnight and at dawn")
    void gameTimeComesOnce() {
        for (String at : List.of("06:00", "18:00", "05:59")) {
            EventStart start = new EventStart();
            start.setAt(at);
            int came = 0;
            for (long tick = 7; tick < 3 * EventStart.GAME_DAY + 7; tick += 13) if (start.isBetween(tick, tick + 13)) came++;
            assertThat(came).as(at).isEqualTo(3);
        }
        EventStart dusk = new EventStart();
        dusk.setAt("18:00");
        assertThat(dusk.isBetween(11_999, 12_000)).isTrue();
        assertThat(dusk.isBetween(12_000, 12_001)).isFalse();
        assertThat(dusk.ticksUntil(11_990)).isEqualTo(10);
        assertThat(dusk.ticksUntil(12_000)).isEqualTo(EventStart.GAME_DAY);
    }

    @Test
    @DisplayName("A real time skips the days that are not meant")
    void realTime() {
        EventStart start = new EventStart();
        start.setAt("20:00");
        ZonedDateTime sundayNight = ZonedDateTime.parse("2026-12-27T20:00:00+01:00[Europe/Berlin]");
        assertThat(start.next(sundayNight, day -> true)).contains(sundayNight.plusDays(1));
        assertThat(start.next(sundayNight.minusSeconds(1), day -> true)).contains(sundayNight);
        start.setDays(List.of(DayOfWeek.SATURDAY));
        assertThat(start.next(sundayNight, day -> true)).contains(sundayNight.plusDays(6));
        CalendarDays march = CalendarDays.parse("03-01..03-10").orElseThrow();
        assertThat(start.next(sundayNight, march::contains).orElseThrow().toLocalDate()).isEqualTo("2027-03-06");
        CalendarDays over = CalendarDays.parse("2026-01-01..2026-02-01").orElseThrow();
        assertThat(start.next(sundayNight, over::contains)).isEmpty();
    }

    // ---- calendar ----

    @ParameterizedTest
    @CsvSource({"12-20..01-06,2026-12-20,true", "12-20..01-06,2027-01-06,true", "12-20..01-06,2027-01-07,false",
            "10-31,2026-10-31,true", "10-31,2026-11-01,false", "02-29,2028-02-29,true",
            "2026-12-24..2026-12-26,2026-12-26,true", "2026-12-24..2026-12-26,2027-12-26,false"})
    @DisplayName("Holidays come back every year, unless they name one")
    void holidays(String days, String day, boolean isOne) {
        assertThat(CalendarDays.parse(days).orElseThrow().contains(LocalDate.parse(day))).isEqualTo(isOne);
    }

    @Test
    void badDays() {
        for (String days : List.of("", "13-01", "1-1", "12-24..2026-12-26", "2026-12-26..2026-12-24", "24.12.")) {
            assertThat(CalendarDays.parse(days)).as(days).isEmpty();
        }
        assertThat(CalendarDays.parse("12-20..01-06").orElseThrow().asText()).isEqualTo("12-20..01-06");
        assertThatThrownBy(() -> new CalendarDays("24.12.", "", "")).hasMessageContaining("12-24");
    }

    @Test
    void calendarOfAnEvent() {
        WorldEvent event = new WorldEvent(ID, "Raid");
        assertThat(event.isOpenOn(LocalDate.parse("2026-07-01"))).isTrue();
        event.setCalendar(List.of(new CalendarDays("10-25", "11-02", "Night of Lanterns")));
        assertThat(event.isOpenOn(LocalDate.parse("2026-07-01"))).isFalse();
        assertThat(event.holidayOn(LocalDate.parse("2026-10-31"))).contains("Night of Lanterns");
    }

    // ---- strength ----

    @Test
    @DisplayName("Every player after the first adds the same, up to the limit")
    void growth() {
        EventGrowth growth = new EventGrowth();
        growth.setMaxPlayers(3);
        assertThat(growth.count(5, 0)).isEqualTo(5);
        assertThat(growth.count(5, 1)).isEqualTo(5);
        assertThat(growth.count(5, 2)).isEqualTo(8);
        assertThat(growth.count(5, 40)).isEqualTo(10);
        assertThat(growth.health(2)).isEqualTo(1.1);
        assertThat(growth.damage(40)).isEqualTo(1);
    }
}
