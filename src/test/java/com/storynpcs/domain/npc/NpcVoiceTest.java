package com.storynpcs.domain.npc;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Spoken lines, sounds and availability as an author writes them. */
class NpcVoiceTest {

    @Test
    @DisplayName("A line is picked by the roll and gets the names filled in")
    void pick() {
        var voice = new NpcVoice();
        voice.setLinesFor(NpcVoice.Moment.INTERACT, List.of("Hello @player", "I am @npc"));
        assertEquals("Hello Vlad", voice.pick(NpcVoice.Moment.INTERACT, bound -> 0, "Mira", "Vlad").orElseThrow());
        assertEquals("I am Mira", voice.pick(NpcVoice.Moment.INTERACT, bound -> bound - 1, "Mira", "Vlad").orElseThrow());
        assertEquals("Hello traveller", voice.pick(NpcVoice.Moment.INTERACT, bound -> 0, "Mira", null).orElseThrow());
        assertTrue(voice.pick(NpcVoice.Moment.DEATH, bound -> 0, "Mira", "Vlad").isEmpty());
    }

    @Test
    @DisplayName("Blank lines are dropped; too long and too many are refused without losing the old ones")
    void limits() {
        var voice = new NpcVoice();
        voice.setLinesFor(NpcVoice.Moment.IDLE, List.of(" Hm. ", "", "  "));
        assertEquals(List.of("Hm."), voice.linesFor(NpcVoice.Moment.IDLE));
        assertThrows(IllegalArgumentException.class,
                () -> voice.setLinesFor(NpcVoice.Moment.IDLE, List.of("x".repeat(257))));
        assertThrows(IllegalArgumentException.class,
                () -> voice.setLinesFor(NpcVoice.Moment.IDLE, Collections.nCopies(17, "x")));
        assertThrows(IllegalArgumentException.class, () -> voice.setSounds(Map.of(NpcVoice.Cue.HURT, "Bad Id")));
        assertThrows(IllegalArgumentException.class, () -> voice.setPitch(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> voice.setIdleSeconds(4));
        assertThrows(IllegalArgumentException.class, () -> voice.setRange(65));
        assertEquals(List.of("Hm."), voice.linesFor(NpcVoice.Moment.IDLE));
    }

    @Test
    @DisplayName("Voice and availability survive a save, with lowercase names")
    void roundTrip() {
        var npc = new NpcDefinition(NamespacedId.of("storynpcs", "mira"), "Mira");
        String plain = NpcDefinitionSerde.toJson(npc);
        assertFalse(plain.contains("voice") || plain.contains("availability"), "unused blocks stay out of the file");

        var voice = new NpcVoice();
        voice.setLinesFor(NpcVoice.Moment.DEATH, List.of("Farewell"));
        voice.setSound(NpcVoice.Cue.HURT, "minecraft:entity.villager.hurt");
        npc.setVoice(voice);
        var availability = new NpcAvailability();
        availability.setOtherwise(NpcAvailability.Otherwise.REFUSE);
        availability.setRefusal("Not today.");
        availability.setConditions(List.of(
                new DialogueCondition(DialogueCondition.Type.TIME_OF_DAY, "NIGHT", "==", "")));
        npc.setAvailability(availability);

        String json = NpcDefinitionSerde.toJson(npc);
        assertTrue(json.contains("\"death\""), json);
        assertTrue(json.contains("\"hurt\""), json);
        var again = NpcDefinitionSerde.fromJson(json).orElseThrow();
        assertEquals(json, NpcDefinitionSerde.toJson(again));
        assertEquals("Not today.", again.getAvailability().getRefusal());
    }

    @Test
    @DisplayName("At most eight conditions, none of them null")
    void availabilityLimits() {
        var availability = new NpcAvailability();
        var one = new DialogueCondition(DialogueCondition.Type.PLAYER_LEVEL, "LEVEL", ">=", "5");
        assertThrows(IllegalArgumentException.class, () -> availability.setConditions(Collections.nCopies(9, one)));
        assertThrows(IllegalArgumentException.class,
                () -> availability.setConditions(Collections.singletonList(null)));
        assertTrue(availability.getConditions().isEmpty());
    }
}
