package com.storynpcs.domain.dungeon;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.domain.board.BoardReset;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.domain.quest.RepeatSchedule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DungeonBookTest {

    private static final NamespacedId CRYPT = NamespacedId.of("storynpcs:crypt");
    /** A Sunday, so the day after is another week. */
    private static final Instant TODAY = Instant.parse("2026-12-27T12:00:00Z");
    private static final Instant TOMORROW = Instant.parse("2026-12-28T12:00:00Z");

    private final PlayerProgression player = new PlayerProgression(UUID.randomUUID());
    private Dungeon dungeon;

    @BeforeEach
    void setUp() {
        dungeon = new Dungeon(CRYPT, "Crypt");
        for (String key : new String[] {"hard", "nightmare"}) {
            DungeonDifficulty next = new DungeonDifficulty(key, key);
            next.setAfterPrevious(true);
            dungeon.getDifficulties().add(next);
        }
    }

    private static BoardReset.Period day(Instant now) { return BoardReset.DAILY.periodAt(now, RepeatSchedule.utcDefault(), 0); }

    private DungeonBook at(Instant now) {
        return new DungeonBook(player, dungeon, dungeon.getReset().periodAt(now, RepeatSchedule.utcDefault(), 0));
    }

    @Test
    @DisplayName("So many chests a day; the next day brings new ones")
    void chests() {
        assertThat(at(TODAY).chestsLeft()).isEqualTo(DungeonBook.NO_LIMIT);
        assertThat(at(TODAY).takeChest()).as("without a limit it always works").isTrue();
        dungeon.setChests(2);
        assertThat(at(TODAY).chestsLeft()).as("what was opened before the limit counts").isEqualTo(1);
        assertThat(at(TODAY).takeChest()).isTrue();
        assertThat(at(TODAY).takeChest()).isFalse();
        assertThat(at(TOMORROW).chestsLeft()).isEqualTo(2);
        assertThat(at(TOMORROW).takeChest()).isTrue();
        assertThat(at(TOMORROW).chestsLeft()).isEqualTo(1);
        dungeon.setChests(1);
        assertThat(at(TOMORROW).chestsLeft()).as("a lower limit later on never goes below nothing").isZero();
    }

    @Test
    @DisplayName("Looking at a dungeon leaves no trace in the record of the player")
    void lookingLeavesNothing() {
        at(TODAY).chestsLeft();
        at(TODAY).isOpen(1);
        assertThat(player.getDungeons()).isEmpty();
    }

    @Test
    @DisplayName("A harder difficulty opens after the one before it, and only the best time stays")
    void difficulties() {
        assertThat(at(TODAY).isOpen(0)).isTrue();
        assertThat(at(TODAY).isOpen(1)).isFalse();
        assertThat(at(TODAY).finish("normal", 300)).isTrue();
        assertThat(at(TODAY).finish("normal", 320)).isFalse();
        assertThat(at(TODAY).finish("normal", 280)).isTrue();
        assertThat(at(TOMORROW).best("normal")).isEqualTo(280);
        assertThat(at(TOMORROW).times("normal")).isEqualTo(3);
        assertThat(at(TODAY).isOpen(1)).isTrue();
        assertThat(at(TODAY).isOpen(2)).isFalse();
    }

    @Test
    @DisplayName("The bonus of the random dungeon comes once a day, whichever dungeon it is")
    void randomBonus() {
        assertThat(at(TODAY).takeRandomBonus(day(TODAY))).isTrue();
        Dungeon other = new Dungeon(NamespacedId.of("storynpcs:mine"), "Mine");
        assertThat(new DungeonBook(player, other, day(TODAY)).takeRandomBonus(day(TODAY))).isFalse();
        assertThat(at(TOMORROW).takeRandomBonus(day(TOMORROW))).isTrue();
    }

    @Test
    @DisplayName("A quest can ask for a dungeon, for a difficulty or a harder one, or for any")
    void aims() {
        at(TODAY).finish("normal", 100);
        at(TODAY).finish("nightmare", 100);
        DungeonAim any = DungeonAim.parse("*").orElseThrow(), crypt = DungeonAim.parse("storynpcs:crypt").orElseThrow();
        DungeonAim hard = DungeonAim.parse(" storynpcs:crypt#hard ").orElseThrow();
        assertThat(any.times(player, null)).isEqualTo(2);
        assertThat(crypt.times(player, dungeon)).isEqualTo(2);
        assertThat(hard.times(player, dungeon)).isEqualTo(1);
        assertThat(hard.times(player, null)).as("nobody knows what is harder in a dungeon that is gone").isZero();
        assertThat(hard.means(CRYPT, dungeon, "nightmare")).isTrue();
        assertThat(hard.means(CRYPT, dungeon, "normal")).isFalse();
        assertThat(crypt.means(NamespacedId.of("storynpcs:mine"), null, "normal")).isFalse();
        assertThat(hard).hasToString("storynpcs:crypt#hard");
        assertThat(DungeonAim.parse("crypt of doom")).isEmpty();
        assertThat(DungeonAim.parse("storynpcs:crypt#")).isEmpty();
        assertThat(DungeonAim.parse(null)).isEmpty();
    }

    @Test
    @DisplayName("The record of a player is the same after it was saved and read again")
    void recordIsKept() throws Exception {
        dungeon.setChests(3);
        at(TODAY).takeChest();
        at(TODAY).finish("normal", 312);
        ObjectMapper json = new ObjectMapper();
        DungeonRecord read = json.readValue(json.writeValueAsString(player.getDungeons().get(CRYPT)), DungeonRecord.class);
        player.getDungeons().put(CRYPT, read.copy());
        assertThat(at(TODAY).chestsLeft()).isEqualTo(2);
        assertThat(at(TODAY).best("normal")).isEqualTo(312);
    }
}
