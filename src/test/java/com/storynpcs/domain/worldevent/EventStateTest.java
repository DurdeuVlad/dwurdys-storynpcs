package com.storynpcs.domain.worldevent;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.persistence.WorldEventStore;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class EventStateTest {

    private static EventSquad squad(int count, boolean fixed) {
        EventSquad squad = new EventSquad();
        squad.setId(NamespacedId.of("minecraft:husk"));
        squad.setCount(count);
        squad.setFixed(fixed);
        return squad;
    }

    @Test
    @DisplayName("More enemies come with more players, and those already beaten stay beaten")
    void grows() {
        List<EventSquad> squads = List.of(squad(4, false), squad(1, true));
        EventState state = new EventState();
        state.muster(squads, new EventGrowth(), 1);
        assertThat(state.left).containsExactly(4, 1);
        state.beaten(0);
        state.grow(squads, new EventGrowth(), 3);
        assertThat(state.total).as("half as many again for each further player, but one captain").containsExactly(8, 1);
        assertThat(state.left()).isEqualTo(8);
        state.grow(squads, new EventGrowth(), 1);
        assertThat(state.left()).as("nobody makes it easier by leaving").isEqualTo(8);
        state.fit(1);
        assertThat(state.left).containsExactly(7);
    }

    @Test
    @DisplayName("Everything that goes on is there again after a restart")
    void saved(@TempDir Path directory) throws Exception {
        NamespacedId id = NamespacedId.of("storynpcs:raid");
        UUID best = UUID.randomUUID(), other = UUID.randomUUID();
        EventState state = new EventState();
        assertThat(state.isEmpty()).isTrue();
        state.phase = EventState.Phase.STAGE;
        state.dimension = "minecraft:overworld";
        state.middle = new EventPoint(1.5, 64, -7);
        state.stage = 2;
        state.phaseTicks = 340;
        state.muster(List.of(squad(5, false)), new EventGrowth(), 2);
        state.help(other, 3);
        state.help(best, 7);
        state.owed.put(best, List.of(EventState.Owed.WON, EventState.Owed.BEST));
        state.waited.add(1200);
        var store = new WorldEventStore(directory);
        store.open();
        store.save(id, state);

        var again = new WorldEventStore(directory);
        again.open();
        assertThat(again.listIds()).containsExactly(id.toString());
        EventState read = again.load(id.toString()).orElseThrow();
        assertThat(read).usingRecursiveComparison().isEqualTo(state);
        assertThat(read.helpers()).containsExactly(best, other);
    }

    @Test
    @DisplayName("An event rests for the minutes of its file")
    void rests() {
        EventState state = new EventState();
        assertThat(state.isResting(10, 1_000_000)).as("it never happened").isFalse();
        state.endedAt = 1_000_000;
        assertThat(state.isResting(10, 1_000_000 + 599_999)).isTrue();
        assertThat(state.isResting(10, 1_000_000 + 600_000)).isFalse();
        assertThat(state.isResting(0, 1_000_000)).isFalse();
    }
}
