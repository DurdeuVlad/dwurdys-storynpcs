package com.storynpcs.editor.npc;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.domain.boss.BossAttack;
import com.storynpcs.domain.boss.BossAttackType;
import com.storynpcs.domain.boss.BossFight;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDefinitionSerde;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormTexts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BossRowsTest {

    private final NpcDefinition npc = new NpcDefinition(NamespacedId.of("storynpcs", "chief"), "Chief");
    private NpcForm form = new NpcForm(npc, EditorCatalog.EMPTY);

    private List<FormField> rows() { return form.fields(FormSection.BOSS, true); }

    private FormField row(String id) {
        return rows().stream().filter(field -> field.id().equals(id)).findFirst().orElse(null);
    }

    private boolean set(String id, String value) {
        FormField field = row(id);
        assertNotNull(field, id);
        return form.set(field, value);
    }

    private void click(String id) {
        FormField field = row(id);
        assertNotNull(field, id);
        field.run().run();
    }

    @Test
    @DisplayName("Turning it on gives a fight that works, turning it off keeps it for later")
    void onAndOff() {
        assertThat(rows()).hasSize(2);
        set("boss.enabled", "true");
        npc.getBoss().validate();
        assertThat(npc.getBoss().getPhases()).hasSize(2);
        assertEquals(2, npc.getDisplay().getBossBarMode(), "players see its health");
        set("boss.enabled", "false");
        assertThat(rows()).hasSize(2);
        assertThat(npc.getBoss().getPhases()).hasSize(2);
        assertFalse(npc.getBoss().isEnabled());
    }

    @Test
    @DisplayName("A phase opens on a click, and only one at a time; so does an attack")
    void opens() {
        set("boss.enabled", "true");
        click("boss.phases.0");
        assertNotNull(row("boss.phases.0.line"));
        assertNull(row("boss.phases.0.below"), "the first begins with the fight");
        click("boss.phases.1");
        assertNull(row("boss.phases.0.line"));
        assertNotNull(row("boss.phases.1.below"));
        click("boss.phases.1.attacks.0");
        assertNotNull(row("boss.phases.1.attacks.0.length"));
        assertNull(row("boss.phases.1.attacks.0.radius"), "a charge has no radius");
        click("boss.phases.1");
        assertNull(row("boss.phases.1.below"));
    }

    @Test
    @DisplayName("New phases and attacks fit what is there, and any can go again")
    void addAndRemove() {
        set("boss.enabled", "true");
        click("boss.phases.add");
        npc.getBoss().validate();
        assertEquals(25, npc.getBoss().phase(2).getBelowHealthPercent());
        click("boss.phases.2.attacks.add");
        set("boss.phases.2.attacks.0.type", "HELPERS");
        npc.getBoss().validate();
        assertEquals(BossAttackType.HELPERS, npc.getBoss().phase(2).getAttacks().getFirst().getType());
        assertNotNull(row("boss.phases.2.attacks.0.helper"), "it stays open");
        row("boss.phases.0").remove().run();
        npc.getBoss().validate();
        assertThat(npc.getBoss().getPhases()).hasSize(2);
        while (row("boss.phases.0") != null) row("boss.phases.0").remove().run();
        npc.getBoss().validate();
    }

    @Test
    @DisplayName("A phase that would never begin, or begin out of order, is refused with the reason")
    void phaseOrder() {
        set("boss.enabled", "true");
        click("boss.phases.add");
        assertFalse(set("boss.phases.2.below", "70"));
        assertEquals("gui.storynpcs.npc_form.boss.phase.before", form.error(row("boss.phases.2.below")).key());
        assertFalse(set("boss.phases.2.below", ""));
        assertTrue(set("boss.phases.2.after", "30"));
        assertTrue(set("boss.phases.2.below", ""));
        npc.getBoss().validate();
    }

    @Test
    @DisplayName("Only what an author changes gets into the file")
    void keepsDefaultsOut() {
        set("boss.enabled", "true");
        click("boss.attacks.0");
        String before = NpcDefinitionSerde.toJson(npc);
        for (FormField field : rows()) {
            if (field.holdsValue()) assertTrue(form.set(field, form.value(field)), field.id());
        }
        assertEquals(before, NpcDefinitionSerde.toJson(npc));
        BossAttack slam = npc.getBoss().getAttacks().getFirst();
        assertNull(slam.getRadius());
        set("boss.attacks.0.radius", "6");
        assertEquals(6.0, slam.getRadius());
    }

    @Test
    @DisplayName("Spells are offered only where a mod can cast them")
    void spellsNeedTheirMod() {
        npc.setBoss(new BossFight());
        npc.getBoss().setAttacks(List.of(new BossAttack(BossAttackType.CIRCLE)));
        click("boss.attacks.0");
        assertThat(row("boss.attacks.0.type").options()).noneMatch(option -> option.value().equals("SPELL"));
        var fireball = new EditorCatalog.Entry("irons_spellbooks:fireball", "Fireball (Fire)");
        form = new NpcForm(npc, new EditorCatalog(Map.of(), List.of(),
                Map.of("irons_spellbooks:npc_spell", List.of(fireball))));
        click("boss.attacks.0");
        assertTrue(set("boss.attacks.0.type", "SPELL"));
        assertTrue(set("boss.attacks.0.spell_level", "3"));
        assertEquals(3, npc.getBoss().getAttacks().getFirst().getSpellLevel());
        npc.getBoss().validate();
    }

    @Test
    @DisplayName("Every row of a boss with every type of attack has a text that fits, and can be written back")
    void textsFit() throws IOException {
        Map<String, String> english = new ObjectMapper().readValue(
                Path.of("src/main/resources/assets/storynpcs/lang/en_us.json").toFile(), new TypeReference<>() {});
        var texts = new FormTexts(english);
        NpcStarter.BOSS.applyTo(npc, EditorCatalog.EMPTY, text -> english.get(text.key()), "Chief");
        npc.getBoss().getPhases().get(1).setAttacks(java.util.Arrays.stream(BossAttackType.values()).map(type -> {
            var attack = new BossAttack(type);
            if (type == BossAttackType.HELPERS) attack.setHelper("minecraft:zombie");
            if (type == BossAttackType.SPELL) attack.setSpell("irons_spellbooks:fireball");
            if (type.marksGround()) attack.setEffect("minecraft:slowness");
            return attack;
        }).toList());
        npc.getBoss().validate();
        form = new NpcForm(npc, EditorCatalog.EMPTY);
        String before = NpcDefinitionSerde.toJson(npc);
        check(texts);
        for (int phase = 0; phase < 3; phase++) {
            click("boss.phases." + phase);
            check(texts);
            for (int attack = 0; attack < npc.getBoss().phase(phase).getAttacks().size(); attack++) {
                click("boss.phases." + phase + ".attacks." + attack);
                check(texts);
            }
        }
        assertEquals(before, NpcDefinitionSerde.toJson(npc));
        assertThat(texts.missing()).isEmpty();
        assertThat(texts.tooWide()).isEmpty();
    }

    private void check(FormTexts texts) {
        var ids = new HashSet<String>();
        for (FormField field : rows()) {
            assertTrue(ids.add(field.id()), "two rows are called " + field.id());
            texts.check(field, 88);
            if (field.holdsValue()) assertTrue(form.set(field, form.value(field)), field.id() + " refuses its own value");
        }
    }
}
