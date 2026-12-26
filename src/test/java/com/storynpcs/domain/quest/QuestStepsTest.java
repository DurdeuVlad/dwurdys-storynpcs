package com.storynpcs.domain.quest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class QuestStepsTest {

    private static final List<QuestObjective> QUEST = List.of(
            new QuestObjective("kill", QuestObjective.Type.KILL_ENTITY, "zombie", 3),
            new QuestObjective("wood", QuestObjective.Type.COLLECT_ITEM, "oak_log", 4),
            new QuestObjective("report", QuestObjective.Type.TALK_TO_NPC, "storynpcs:bram", 1),
            new QuestObjective("cave", QuestObjective.Type.VISIT_LOCATION, "1,2,3", 1));

    private static List<String> next(String... done) {
        return QuestSteps.next(QUEST, o -> Set.of(done).contains(o.getId())).stream()
                .map(QuestObjective::getId).toList();
    }

    @Test
    void everythingBeforeTheNextTalkCanBeDoneInAnyOrder() {
        assertThat(next()).containsExactly("kill", "wood");
        assertThat(next("kill")).containsExactly("wood");
    }

    @Test
    void theTalkComesOnceEverythingBeforeItIsDone() {
        assertThat(next("kill", "wood")).containsExactly("report");
        assertThat(next("kill", "wood", "report")).containsExactly("cave");
        assertThat(next("kill", "wood", "report", "cave")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "none", "storynpcs:mill", "10,64,-20", "minecraft:the_nether@1,2,3,16",
            "place:old mine", "npc:storynpcs:bram"})
    void guidesThatAnArrowCanFollow(String guide) {
        assertThat(QuestTargets.isGuide(guide)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"the old mine", "biome:plains", "structure:village", "npc:", "npc:Bram the Smith", "1,2"})
    void guidesThatLeadNowhere(String guide) {
        assertThat(QuestTargets.isGuide(guide)).isFalse();
    }
}
