package com.storynpcs.command;

import com.storynpcs.domain.boss.BossAttackType;
import com.storynpcs.domain.boss.BossFight;
import com.storynpcs.domain.npc.NpcInventory.ItemSlot;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BossPathTest {

    private static BossFight twoPhases() {
        BossFight boss = BossPath.add(null, "attacks", "circle");
        boss = BossPath.add(boss, "phases", "");
        boss = BossPath.add(boss, "phases", "50");
        return BossPath.add(boss, "phases.2.attacks", "cone");
    }

    @Test
    @DisplayName("A whole boss can be made with commands alone")
    void fromNothing() {
        BossFight boss = twoPhases();
        assertTrue(boss.isEnabled());
        boss = BossPath.set(boss, "phases.2.attacks.1.radius", "7.5");
        boss = BossPath.set(boss, "phases.2.line", "Now you will see, 100 percent!");
        boss = BossPath.set(boss, "phases.2.look.modelSize", "8");
        boss = BossPath.set(boss, "phases.2.look.equipment.RIGHT_HAND.itemId", "minecraft:iron_axe");
        boss = BossPath.add(boss, "phases.1.attacks", "helpers minecraft:zombie");
        boss = BossPath.set(boss, "attacks.1.aim", "farthest");
        boss = BossPath.add(boss, "phases.2.attacks", "spell irons_spellbooks:fireball");
        assertEquals("irons_spellbooks:fireball", boss.phase(1).getAttacks().get(boss.phase(1).getAttacks().size() - 1).getSpell());
        assertEquals(7.5, boss.phase(1).getAttacks().get(0).size());
        assertEquals("Now you will see, 100 percent!", boss.phase(1).getLine());
        assertEquals(8, boss.phase(1).getLook().getModelSize());
        assertEquals("minecraft:iron_axe", boss.phase(1).getLook().getEquipment().get(ItemSlot.RIGHT_HAND).itemId().toString());
        assertEquals(BossAttackType.HELPERS, boss.phase(0).getAttacks().get(0).getType());
    }

    @Test
    @DisplayName("None gives back the default, remove takes out the entry that is named")
    void takesAway() {
        BossFight boss = BossPath.set(twoPhases(), "arenaRadius", "12");
        assertNull(BossPath.set(boss, "arenaRadius", "none").getArenaRadius());
        assertEquals(1, BossPath.remove(boss, "phases.1").getPhases().size());
        assertThat(BossPath.remove(boss, "phases.2.attacks.1").phase(1).getAttacks()).isEmpty();
        assertThatThrownBy(() -> BossPath.remove(boss, "music")).hasMessageContaining("not set");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "phases.3.line | hi | only 2",
            "phases.0.line | hi | no 'phases.0.line'",
            "phase.1.line | hi | no 'phase.1.line'",
            "attacks.1.radius | big | attacks.1.radius",
            "attacks.1.radius | 900 | radius",
            "attacks.1.type | kick | attacks.1.type",
            "phases.2.belowHealthPercent | none | phase 2",
            "phases.1 | 5 | whole entry",
            "phases.1. | 5 | whole entry"})
    @DisplayName("What does not fit is refused with the reason and changes nothing")
    void refuses(String path, String value, String reason) {
        BossFight boss = twoPhases();
        assertThatThrownBy(() -> BossPath.set(boss, path, value))
                .isInstanceOfAny(IllegalArgumentException.class, IllegalStateException.class).hasMessageContaining(reason);
        assertEquals(2, boss.getPhases().size());
    }

    @Test
    @DisplayName("Tab completion offers the names of the file and the entries that exist")
    void suggests() {
        BossFight boss = twoPhases();
        assertThat(BossPath.suggest(null, "")).contains("arenaRadius", "attacks", "phases").doesNotContain("extent");
        assertThat(BossPath.suggest(boss, "phases.")).containsExactly("phases.1", "phases.2");
        assertThat(BossPath.suggest(boss, "phases.2.attacks.1.r")).contains("phases.2.attacks.1.radius");
        assertThat(BossPath.suggest(boss, "phases.2.look.equipment.")).contains("phases.2.look.equipment.RIGHT_HAND");
        assertThat(BossPath.suggest(boss, "nonsense.")).isEmpty();
        assertThat(BossPath.suggestValues("attacks.1.aim", false)).contains("random", "none");
        assertThat(BossPath.suggestValues("attacks", true)).contains("circle", "shield");
        assertThat(BossPath.suggestValues("skipPhases", false)).contains("true", "false");
    }
}
