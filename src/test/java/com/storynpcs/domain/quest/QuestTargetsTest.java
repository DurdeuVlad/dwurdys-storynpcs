package com.storynpcs.domain.quest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static com.storynpcs.domain.quest.QuestTargets.PlaceKind.*;
import static org.assertj.core.api.Assertions.assertThat;

class QuestTargetsTest {

    private static boolean kill(String target) {
        return QuestTargets.matchesKill(target, "minecraft:skeleton", "minecraft:skeletons"::equals,
                "storynpcs:bandit", "storynpcs:outlaws");
    }

    @Test
    void killTargetsMatchTypeTagNpcAndFaction() {
        assertThat(kill("minecraft:skeleton")).isTrue();
        assertThat(kill("skeleton")).isTrue();
        assertThat(kill("#minecraft:skeletons")).isTrue();
        assertThat(kill("#skeletons")).isTrue();
        assertThat(kill("storynpcs:bandit")).isTrue();
        assertThat(kill("faction:storynpcs:outlaws")).isTrue();
    }

    @Test
    void killTargetsRejectEverythingElse() {
        assertThat(kill("minecraft:zombie")).isFalse();
        assertThat(kill("#minecraft:undead")).isFalse();
        assertThat(kill("faction:storynpcs:town_guard")).isFalse();
        assertThat(kill("")).isFalse();
        assertThat(kill(null)).isFalse();
        assertThat(QuestTargets.matchesKill("faction:storynpcs:outlaws", "minecraft:pig", t -> false, null, null))
                .isFalse();
    }

    @Test
    void placesParseEveryAuthoredForm() {
        assertThat(QuestTargets.parsePlace("storynpcs:harbor").orElseThrow().kind()).isEqualTo(TRANSPORT_LOCATION);
        var plain = QuestTargets.parsePlace("10, 64, -20").orElseThrow();
        assertThat(plain.kind()).isEqualTo(COORDINATES);
        assertThat(plain.dimension()).isNull();
        assertThat(plain.z()).isEqualTo(-20.0);
        assertThat(plain.radius()).isEqualTo(QuestTargets.DEFAULT_RADIUS);
        var nether = QuestTargets.parsePlace("the_nether@1,2,3,40").orElseThrow();
        assertThat(nether.dimension()).isEqualTo("minecraft:the_nether");
        assertThat(nether.radius()).isEqualTo(40.0);
        assertThat(QuestTargets.parsePlace("biome:plains").orElseThrow().id()).isEqualTo("minecraft:plains");
        assertThat(QuestTargets.parsePlace("structure:#minecraft:village").orElseThrow().id())
                .isEqualTo("#minecraft:village");
        var mill = QuestTargets.parsePlace("place:Old mill").orElseThrow();
        assertThat(mill.kind()).isEqualTo(QuestTargets.PlaceKind.QUEST_LOCATION);
        assertThat(mill.id()).isEqualTo("Old mill");
        assertThat(QuestTargets.parsePlace("dimension:the_end").orElseThrow().kind()).isEqualTo(DIMENSION);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "market square", "1,2", "1,2,3,4,5", "1,2,x", "1,2,3,0", "1,2,3,9999",
            "NaN,1,2", "biome:", "place:", "place: ", "dimension:#a:b", "bad dim@1,2,3"})
    void untrackableTextIsEmptyNotAnError(String target) {
        assertThat(QuestTargets.parsePlace(target)).isEmpty();
    }

    private static boolean fish(String target) {
        return QuestTargets.matchesThing(target, "minecraft:cod", "minecraft:fishes"::equals);
    }

    @Test
    void itemsAndBlocksMatchByIdTagOrAnything() {
        assertThat(fish("minecraft:cod")).isTrue();
        assertThat(fish("cod")).isTrue();
        assertThat(fish("#fishes")).isTrue();
        assertThat(fish(QuestTargets.ANY)).isTrue();
        assertThat(fish("salmon")).isFalse();
        assertThat(fish("#logs")).isFalse();
        assertThat(fish("")).isFalse();
        assertThat(fish(null)).isFalse();
    }

    @Test
    void aBlockIsAKindOrOneInTheWorld() {
        assertThat(QuestTargets.blockAt("the_nether@1,2,3")).get().extracting(QuestTargets.Place::dimension)
                .isEqualTo("minecraft:the_nether");
        assertThat(QuestTargets.blockAt("minecraft:bell")).isEmpty();
        assertThat(QuestTargets.isBlock("#beds")).isTrue();
        assertThat(QuestTargets.isBlock("1,2,3")).isTrue();
        assertThat(QuestTargets.isBlock("1,2")).isFalse();
        assertThat(QuestTargets.isBlock("the old bell")).isFalse();
    }
}
