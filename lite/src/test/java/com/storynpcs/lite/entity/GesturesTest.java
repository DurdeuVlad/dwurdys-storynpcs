package com.storynpcs.lite.entity;

import com.storynpcs.domain.animation.ReadyAnimations;
import com.storynpcs.domain.npc.NpcEmote;
import com.storynpcs.lite.entity.Gestures.Gesture;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class GesturesTest {
    @Test void everyEmoteIsShown() {
        for (NpcEmote emote : NpcEmote.values()) {
            if (emote != NpcEmote.NONE) assertNotEquals(Gesture.NONE, Gestures.like(emote), emote.name());
        }
    }

    /** The README names these three. A new animation of the mod has to be shown or named there too. */
    @Test void onlyThreeReadyAnimationsAreNotShown() {
        Set<String> missing = ReadyAnimations.list().stream().map(animation -> animation.getId().getPath())
                .filter(name -> Gestures.like(name) == Gesture.NONE).collect(Collectors.toSet());
        assertEquals(Set.of("think", "cry", "somersault"), missing);
    }
}
