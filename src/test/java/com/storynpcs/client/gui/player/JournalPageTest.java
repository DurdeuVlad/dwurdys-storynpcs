package com.storynpcs.client.gui.player;

import com.storynpcs.domain.panel.PlayerPanels.BossRow;
import com.storynpcs.domain.panel.PlayerPanels.OfferRow;
import com.storynpcs.domain.panel.PlayerPanels.PlaceRow;
import com.storynpcs.domain.panel.PlayerPanels.QuestDetails;
import com.storynpcs.domain.panel.PlayerPanels.QuestLogView;
import com.storynpcs.domain.panel.PlayerPanels.QuestRow;
import com.storynpcs.domain.quest.GuideSpot;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JournalPageTest {

    private static final GuideSpot HERE = GuideSpot.npc("minecraft:overworld", 1, 2, 3);

    private static QuestRow quest(String id, String status) {
        return new QuestRow(id, id, status, List.of(), false, QuestDetails.EMPTY);
    }

    private static OfferRow offer(String id) {
        return new OfferRow(id, id, "Bram", new QuestDetails("", List.of(), List.of(), HERE));
    }

    private final QuestLogView view = new QuestLogView(
            List.of(quest("a:wolves", "IN_PROGRESS"), quest("a:daily", "COMPLETED"), quest("a:old", "COMPLETED")),
            List.of(), 1, List.of(offer("a:daily"), offer("a:new")),
            List.of(new BossRow("a:ogre", "Ogre", "", false, HERE)),
            List.of(new PlaceRow("a:mill", "Mill", false, HERE), new PlaceRow("a:inn", "Inn", true, HERE)), "");

    @Test
    void questsAreGroupedAndEachIsListedOnce() {
        assertThat(JournalPage.QUESTS.rows(view)).extracting(JournalPage.Row::key).containsExactly(
                null, "quest:a:wolves", null, "quest:a:daily", "quest:a:new", null, "quest:a:old");
        assertThat(JournalPage.QUESTS.rows(view)).filteredOn(r -> r.key() == null)
                .extracting(JournalPage.Row::title).containsExactly("running", "offers", "done");
        assertThat(JournalPage.QUESTS.count(view)).as("what is done is not left to do").isEqualTo(3);
    }

    @Test
    void onlyWhatIsLeftToDoCanBeFollowed() {
        assertThat(JournalPage.QUESTS.rows(view)).filteredOn(JournalPage.Row::canFollow)
                .extracting(JournalPage.Row::key)
                .containsExactly("quest:a:wolves", "quest:a:daily", "quest:a:new");
    }

    @Test
    void bossesAndPlacesSayWhatIsNotThereYet() {
        assertThat(JournalPage.BOSSES.rows(view)).extracting(JournalPage.Row::note).containsExactly("beaten");
        assertThat(JournalPage.PLACES.rows(view)).extracting(JournalPage.Row::note).containsExactly("not_found", null);
    }
}
