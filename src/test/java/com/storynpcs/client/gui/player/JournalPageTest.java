package com.storynpcs.client.gui.player;

import com.storynpcs.domain.panel.PlayerPanels.BossRow;
import com.storynpcs.domain.panel.PlayerPanels.DungeonRow;
import com.storynpcs.domain.panel.PlayerPanels.EventRow;
import com.storynpcs.domain.panel.PlayerPanels.DropRow;
import com.storynpcs.domain.panel.PlayerPanels.OfferRow;
import com.storynpcs.domain.panel.PlayerPanels.PlaceRow;
import com.storynpcs.domain.panel.PlayerPanels.QuestDetails;
import com.storynpcs.domain.panel.PlayerPanels.QuestLogView;
import com.storynpcs.domain.panel.PlayerPanels.QuestRow;
import com.storynpcs.domain.panel.PlayerPanels.TitleRow;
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
            List.of(new PlaceRow("a:mill", "Mill", false, HERE), new PlaceRow("a:inn", "Inn", true, HERE)),
            List.of(new TitleRow("a:hero", "Hero", 0x123456, "", true, true, false),
                    new TitleRow("a:miner", "Miner", 0x654321, "Dig", false, false, false)),
            List.of(new EventRow("a:raid", "Raid", "\"now\"", true, new QuestDetails("", List.of(), List.of(), HERE)),
                    new EventRow("a:feast", "Feast", "\"in 2 h\"", false, QuestDetails.EMPTY)),
            List.of(new DungeonRow("a:crypt", "Crypt", 5, 0, false, QuestDetails.EMPTY)), "");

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
    void pagesWithNothingOnThemHaveNoTab() {
        assertThat(JournalPage.of(view)).containsExactly(JournalPage.values());
        assertThat(JournalPage.of(new QuestLogView(List.of(), List.of(), 1))).containsExactly(JournalPage.QUESTS);
    }

    @Test
    void nobodyIsLedWhereTheServerDoesNotTell() {
        var silent = new QuestLogView(List.of(quest("a:wolves", "IN_PROGRESS")), List.of(), 1,
                List.of(new OfferRow("a:new", "New", "Bram", QuestDetails.EMPTY)),
                List.of(new BossRow("a:ogre", "Ogre", "", true, null)), List.of(), List.of(), List.of(), List.of(), "");
        assertThat(JournalPage.QUESTS.rows(silent)).filteredOn(JournalPage.Row::canFollow)
                .extracting(JournalPage.Row::key).containsExactly("quest:a:wolves");
        assertThat(JournalPage.BOSSES.rows(silent)).noneMatch(JournalPage.Row::canFollow);
    }

    @Test
    void bossesAndPlacesSayWhatIsNotThereYet() {
        assertThat(JournalPage.BOSSES.rows(view)).extracting(JournalPage.Row::note).containsExactly("beaten");
        assertThat(JournalPage.PLACES.rows(view)).extracting(JournalPage.Row::note).containsExactly("not_found", null);
    }

    @Test
    void eventsThatGoOnComeBeforeThoseToCome() {
        var rows = JournalPage.EVENTS.rows(view);
        assertThat(rows).extracting(JournalPage.Row::key).containsExactly(null, "event:a:raid", null, "event:a:feast");
        assertThat(rows).extracting(JournalPage.Row::title).containsExactly("now", "Raid", "coming", "Feast");
        assertThat(rows).filteredOn(JournalPage.Row::canFollow).as("nobody knows where the feast is")
                .extracting(JournalPage.Row::title).containsExactly("Raid");
    }

    @Test
    void aBossThatIsNowhereIsStillInTheLog() {
        var beaten = BossRow.gone("a:dragon", "Dragon", "").withLog(2, List.of(new DropRow("minecraft:egg", 1, 0)));
        var old = new QuestLogView(List.of(), List.of(), 1, List.of(), List.of(beaten), List.of(), List.of(), List.of(), List.of(), "");
        assertThat(JournalPage.of(old)).contains(JournalPage.BOSSES);
        assertThat(JournalPage.BOSSES.rows(old)).singleElement().satisfies(row -> {
            assertThat(row.note()).isEqualTo("gone");
            assertThat(row.canFollow()).isFalse();
        });
    }

    @Test
    void titlesAreThoseThePlayerHasAndThoseLeftToEarn() {
        var rows = JournalPage.TITLES.rows(view);
        assertThat(rows).extracting(JournalPage.Row::title).containsExactly("earned", "Hero", "to_earn", "Miner");
        assertThat(rows).extracting(JournalPage.Row::note).containsExactly(null, "worn", null, null);
        assertThat(rows.get(1).color()).isEqualTo(0x123456);
        assertThat(rows.get(3).about().getString()).isEqualTo("Dig");
        assertThat(rows).noneMatch(JournalPage.Row::canFollow);
        assertThat(JournalPage.TITLES.count(view)).as("those that are earned").isEqualTo(1);
    }

    @Test
    void aPageOfTitlesThatNobodyHasYetIsStillThere() {
        var none = new QuestLogView(List.of(), List.of(), 1, null, null, null,
                List.of(new TitleRow("a:miner", "Miner", 0, "", false, false, false)), null, null, "");
        assertThat(JournalPage.of(none)).containsExactly(JournalPage.QUESTS, JournalPage.TITLES);
    }
}
