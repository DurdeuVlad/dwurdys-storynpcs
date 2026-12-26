package com.storynpcs.ai.combat;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class FightLogTest {

    @Test
    void whoStoppedFightingLongAgoIsForgotten() {
        FightLog log = new FightLog();
        UUID early = UUID.randomUUID();
        UUID late = UUID.randomUUID();
        log.note(early, 0);
        log.note(late, 100);
        assertThat(log.fighters(FightLog.MEMORY_TICKS)).containsExactlyInAnyOrder(early, late);
        assertThat(log.fighters(FightLog.MEMORY_TICKS + 1)).containsExactly(late);
        log.note(early, FightLog.MEMORY_TICKS + 2);
        assertThat(log.fighters(FightLog.MEMORY_TICKS + 2)).contains(early);
        log.clear();
        assertThat(log.isEmpty()).isTrue();
    }
}
