package com.storynpcs.zone;

import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestReward;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Larkhill. */
class StarterVillageTest extends BundledZoneTest {

    StarterVillageTest() { super("starter_village", "larkhill"); }

    @Test
    void eightQuestsLeadFromLevelOneToLevelTen() {
        List<Quest> quests = quests();
        assertThat(quests).hasSize(8);
        int points = 0;
        List<Integer> levels = new ArrayList<>();
        for (int i = 0; i < quests.size(); i++) {
            points += quests.get(i).getRewards().stream().filter(one -> one.getType() == QuestReward.Type.EXPERIENCE)
                    .mapToInt(QuestReward::getAmount).sum();
            levels.add(level(points));
            assertThat(quests.get(i).getPrerequisites()).as(quests.get(i).getTitle())
                    .isEqualTo(i == 0 ? List.of() : List.of(quests.get(i - 1).getId()));
        }
        assertThat(levels).containsExactly(2, 3, 4, 5, 6, 7, 8, 10);
    }
}
