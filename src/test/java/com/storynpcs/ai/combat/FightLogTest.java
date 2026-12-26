package com.storynpcs.ai.combat;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class FightLogTest {

    private static final long MEMORY = 6_000;

    @Test
    void whoStoppedFightingLongAgoIsForgotten() {
        FightLog log = new FightLog();
        UUID early = UUID.randomUUID();
        UUID late = UUID.randomUUID();
        log.note(early, 0);
        log.note(late, 100);
        assertThat(log.fighters(MEMORY, MEMORY)).containsExactlyInAnyOrder(early, late);
        assertThat(log.fighters(MEMORY + 1, MEMORY)).containsExactly(late);
        log.note(early, MEMORY + 2);
        assertThat(log.fighters(MEMORY + 2, MEMORY)).contains(early);
        log.clear();
        assertThat(log.isEmpty()).isTrue();
    }
}
