package com.storynpcs.network;

import com.storynpcs.domain.panel.PlayerPanels;
import com.storynpcs.domain.quest.GuideSpot;
import com.storynpcs.domain.role.RoleSerde;
import com.storynpcs.runtime.quest.QuestHudState;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class QuestGuidePayloadTest {

    private static final GuideSpot SPOT = new GuideSpot("minecraft:the_nether", 1.5, -20, 3.5, 8);

    @Test
    void arrowsArriveAsTheyWereSent() {
        var sent = new ClientboundQuestGuidePayload(new QuestHudState.Guide(
                List.of(new QuestHudState.Arrow(1, 2, SPOT)), true));
        var wire = Unpooled.buffer();
        ClientboundQuestGuidePayload.STREAM_CODEC.encode(wire, sent);
        var received = ClientboundQuestGuidePayload.STREAM_CODEC.decode(wire);
        assertThat(received).isEqualTo(sent);
        assertThat(received.guide().at(1, 2)).contains(SPOT);
        assertThat(received.guide().at(0, 2)).isEmpty();
    }

    @Test
    void journalSurvivesItsJson() {
        var details = new PlayerPanels.QuestDetails("Text", List.of(), List.of(), SPOT);
        var view = new PlayerPanels.QuestLogView(List.of(), List.of(), 3,
                List.of(new PlayerPanels.OfferRow("a:b", "Wolves", "Bram", details)),
                List.of(new PlayerPanels.BossRow("a:ogre", "Ogre", "", false, SPOT)),
                List.of(new PlayerPanels.PlaceRow("a:mill", "Mill", true, SPOT)),
                List.of(new PlayerPanels.TitleRow("a:hero", "Hero", 0xFFD37F, "Be one", true, true, false)),
                List.of(new PlayerPanels.EventRow("a:raid", "Raid", "\"in 5 min\"", false, PlayerPanels.QuestDetails.EMPTY)),
                List.of(new PlayerPanels.DungeonRow("a:crypt", "Crypt", 5, 312, true, details)), "quest:a:b");
        assertThat(RoleSerde.fromJson(RoleSerde.toJson(view), PlayerPanels.QuestLogView.class)).contains(view);
    }

    @Test
    void anOldJournalWithoutTheNewPagesIsStillReadable() {
        var view = RoleSerde.fromJson("{\"quests\":[],\"pending\":[],\"revision\":1}",
                PlayerPanels.QuestLogView.class).orElseThrow();
        assertThat(view.offers()).isEmpty();
        assertThat(view.following()).isEmpty();
    }
}
