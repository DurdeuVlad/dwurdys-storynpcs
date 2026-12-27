package com.storynpcs.domain.boss;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BossFightTest {

    private static NpcDefinition load(String boss, ValidationResult result) {
        return new YamlDefinitionLoader(new DefinitionRegistry())
                .loadNpc("id: \"storynpcs:chief\"\ndisplay:\n  name: \"Chief\"\n" + boss, "chief.yaml", result);
    }

    private static BossFight phases(Integer... health) {
        BossFight boss = new BossFight();
        boss.setPhases(IntStream.range(0, health.length + 1).mapToObj(i -> {
            BossPhase phase = new BossPhase();
            if (i > 0) phase.setBelowHealthPercent(health[i - 1]);
            return phase;
        }).toList());
        return boss;
    }

    @Test
    @DisplayName("A fight in a file is read with its phases, attacks and look")
    void readsAFile() {
        var result = new ValidationResult();
        BossFight boss = load("""
                boss:
                  arenaRadius: 20
                  attacks:
                    - type: CIRCLE
                      radius: 5.5
                  phases:
                    - name: "Alone"
                    - belowHealthPercent: 40
                      line: "Enough!"
                      look: { modelSize: 9 }
                      attacks:
                        - { type: HELPERS, helper: "minecraft:pillager", count: 3 }
                """, result).getBoss();
        assertFalse(result.hasErrors(), result.formatReport(5));
        assertEquals(20, boss.arena());
        assertEquals(5.5, boss.getAttacks().getFirst().size());
        assertEquals(9, boss.phase(1).getLook().getModelSize());
        assertThat(boss.attacksIn(0)).extracting(BossAttack::getType).containsExactly(BossAttackType.CIRCLE);
        assertThat(boss.attacksIn(1)).extracting(BossAttack::getType)
                .containsExactly(BossAttackType.HELPERS, BossAttackType.CIRCLE);
    }

    @Test
    @DisplayName("An NPC without a fight stays without one")
    void noFightByDefault() {
        assertNull(load("", new ValidationResult()).getBoss());
        assertNull(new NpcDefinition(NamespacedId.of("storynpcs", "a"), "A").getBoss());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "attacks: [{type: CIRCLE, radius: 500}] | radius",
            "attacks: [{type: HELPERS}] | helper",
            "attacks: [{type: SPELL}] | spell",
            "attacks: [{type: SPELL, spell: 'irons_spellbooks:fireball', spellLevel: 99}] | spellLevel",
            "phases: [{}, {line: hello}] | phase 2",
            "phases: [{}, {belowHealthPercent: 30}, {belowHealthPercent: 60}] | phase 3",
            "arenaRadius: 2 | arenaRadius",
            "music: 'not an id' | music"})
    @DisplayName("A fight that can't work is refused, and the message names what is wrong")
    void refusesWhatIsWrong(String fight, String named) {
        var result = new ValidationResult();
        load("boss: {" + fight + "}\n", result);
        assertTrue(result.hasErrors(), fight);
        assertThat(result.formatReport(5)).contains(named);
    }

    @ParameterizedTest
    @EnumSource(BossAttackType.class)
    @DisplayName("Every type of attack works with nothing but its type")
    void typesAreCompleteAlone(BossAttackType type) {
        BossAttack attack = new BossAttack(type);
        if (type == BossAttackType.HELPERS) attack.setHelper("minecraft:zombie");
        if (type == BossAttackType.SPELL) attack.setSpell("irons_spellbooks:fireball");
        assertDoesNotThrow(attack::validate);
        assertTrue(attack.warning() >= 10, "players need time to react");
        if (type.marksGround()) assertTrue(attack.hurts() > 0);
    }

    @Test
    @DisplayName("Phases come one at a time, by health or by time, and never go back")
    void phasesInOrder() {
        BossFight boss = phases(60, 30);
        assertEquals(0, boss.phaseAfter(0, 61, 0));
        assertEquals(1, boss.phaseAfter(0, 60, 0));
        assertEquals(1, boss.phaseAfter(0, 5, 0), "not two at once");
        assertEquals(2, boss.phaseAfter(1, 5, 0));
        assertEquals(1, boss.phaseAfter(1, 100, 0), "healing does not go back");
        assertEquals(2, boss.phaseAfter(2, 1, 0));
        assertEquals(1, boss.phaseAfter(0, 60.00001, 0), "a blow stops here, and health is no exact number");

        boss.phase(1).setAfterSeconds(10);
        assertEquals(0, boss.phaseAfter(0, 100, 199));
        assertEquals(1, boss.phaseAfter(0, 100, 200));
    }

    @Test
    @DisplayName("The boss grows with each fighter up to the most that count, and one player meets it as written")
    void growth() {
        BossFight boss = new BossFight();
        assertEquals(1, boss.healthFactor(0));
        assertEquals(1, boss.healthFactor(1));
        assertEquals(2, boss.healthFactor(3));
        assertEquals(boss.healthFactor(20), boss.healthFactor(60));
        boss.setHealthPerPlayerPercent(0);
        assertEquals(1, boss.healthFactor(10));
    }

    @Test
    @DisplayName("Marks cover what they show: circle, cone and line, and not another floor")
    void shapes() {
        var circle = BossShape.circle(0, 64, 0, 4);
        assertTrue(circle.contains(3.9, 64, 0));
        assertFalse(circle.contains(3, 64, 3));
        assertTrue(circle.contains(0, 66, 0), "a jump does not help");
        assertFalse(circle.contains(0, 70, 0));

        // Yaw 0 looks along z.
        var cone = BossShape.cone(0, 64, 0, 0, 6, 90);
        assertTrue(cone.contains(0, 64, 5));
        assertTrue(cone.contains(2, 64, 3));
        assertFalse(cone.contains(4, 64, 3));
        assertFalse(cone.contains(0, 64, -1));

        // Yaw 90 looks along minus x.
        var line = BossShape.line(0, 64, 0, 90, 10, 2);
        assertTrue(line.contains(-9, 64, 0.9));
        assertFalse(line.contains(-9, 64, 1.1));
        assertFalse(line.contains(1, 64, 0));
    }

    @ParameterizedTest
    @CsvSource({"CIRCLE,5,360", "CONE,7,90", "CONE,7,300", "LINE,12,3"})
    @DisplayName("What is drawn is what hits: the pieces per block cover the shape once")
    void drawnIsHit(BossShape.Kind kind, float size, float spread) {
        var shape = new BossShape(kind, 0, 64, 0, 30, size, spread);
        double area = 0;
        for (double[] polygon : MarkGeometry.polygons(shape)) {
            for (int x = -16; x < 16; x++) {
                for (int z = -16; z < 16; z++) {
                    double[] piece = MarkGeometry.cut(polygon, x, z);
                    if (piece == null) continue;
                    double part = area(piece);
                    area += part;
                    if (part < 0.05) continue;
                    double mx = 0, mz = 0;
                    for (int i = 0; i < piece.length; i += 2) {
                        mx += piece[i] * 2 / piece.length;
                        mz += piece[i + 1] * 2 / piece.length;
                    }
                    assertTrue(shape.contains(mx, 64, mz), kind + " draws " + mx + " " + mz + ", which is not hit");
                }
            }
        }
        double exact = kind == BossShape.Kind.LINE ? size * spread : Math.PI * size * size * spread / 360;
        assertThat(area).isCloseTo(exact, within(exact * 0.01));
    }

    private static double area(double[] polygon) {
        double twice = 0;
        for (int i = 0; i < polygon.length; i += 2) {
            int next = (i + 2) % polygon.length;
            twice += polygon[i] * polygon[next + 1] - polygon[next] * polygon[i + 1];
        }
        return Math.abs(twice) / 2;
    }

    @Test
    @DisplayName("A phase without a look of its own changes nothing")
    void emptyLook() {
        assertTrue(new BossLook().changesNothing());
        assertNotNull(new BossPhase().getAttacks());
        assertThatThrownBy(() -> {
            BossFight boss = phases(50);
            boss.phase(1).setAttacks(List.of(new BossAttack(BossAttackType.HELPERS)));
            boss.validate();
        }).hasMessageContaining("helper");
    }
}
