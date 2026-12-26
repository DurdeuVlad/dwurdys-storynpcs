package com.storynpcs.runtime.quest;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dialogue.DialogueEdge;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dialogue.DialogueNode;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcMark;
import com.storynpcs.yaml.DefinitionRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;

class QuestOffersTest {

    private static final NamespacedId WOLVES = NamespacedId.of("test:wolves");
    private static final NamespacedId BREAD = NamespacedId.of("test:bread");
    private static final DialogueCondition ADULTS =
            new DialogueCondition(DialogueCondition.Type.PLAYER_LEVEL, "LEVEL", ">=", "10");
    private static final Predicate<List<DialogueCondition>> CHILD = conditions -> conditions.isEmpty();
    private static final Predicate<List<DialogueCondition>> ADULT = conditions -> true;

    private final DefinitionRegistry registry = new DefinitionRegistry();
    private final QuestOffers offers = new QuestOffers(() -> registry);

    private static DialogueAction action(DialogueAction.Type type, NamespacedId target) {
        return new DialogueAction(type, target.toString(), "");
    }

    /** "hello" with one answer that leads to "more", whose only answer does something. */
    private DialogueGraph talk(String id, DialogueAction action, DialogueCondition... forWhom) {
        var graph = new DialogueGraph(NamespacedId.of("test:" + id), id, "hello");
        var hello = new DialogueNode("hello", "Hello");
        hello.getOptions().add(new DialogueEdge("Any work?", "more"));
        var more = new DialogueNode("more", "Yes");
        var accept = new DialogueEdge("I will do it", "hello"); // a circle must not hang
        accept.setConditions(List.of(forWhom));
        accept.setActions(List.of(action));
        more.getOptions().add(accept);
        graph.addNode(hello);
        graph.addNode(more);
        registry.registerDialogue(graph);
        return graph;
    }

    private NpcDefinition npc(String name, DialogueGraph... talks) {
        var npc = new NpcDefinition(NamespacedId.of("test:" + name), name);
        if (talks.length > 0) npc.setDialogueId(talks[0].getId());
        npc.setMoreDialogues(java.util.Arrays.stream(talks).skip(1).map(DialogueGraph::getId).toList());
        registry.registerNpc(npc);
        return npc;
    }

    @Test
    void findsAQuestDeepInAConversation() {
        var bram = npc("bram", talk("work", action(DialogueAction.Type.START_QUEST, WOLVES)));
        npc("silent");
        assertThat(offers.offeredBy(bram, ADULT)).containsExactly(WOLVES);
        assertThat(offers.givers()).containsExactly(bram.getId());
    }

    @Test
    void anAnswerThatIsHiddenFromThePlayerOffersNothing() {
        var bram = npc("bram", talk("work", action(DialogueAction.Type.START_QUEST, WOLVES), ADULTS));
        assertThat(offers.offeredBy(bram, CHILD)).isEmpty();
        assertThat(offers.offeredBy(bram, ADULT)).containsExactly(WOLVES);
        assertThat(offers.givers()).contains(bram.getId());
    }

    @Test
    void onlyTheConversationThatOpensCounts() {
        var first = talk("first", action(DialogueAction.Type.START_QUEST, WOLVES));
        first.setAvailability(List.of(ADULTS));
        var bram = npc("bram", first, talk("second", action(DialogueAction.Type.START_QUEST, BREAD)));
        assertThat(offers.offeredBy(bram, ADULT)).containsExactly(WOLVES);
        assertThat(offers.offeredBy(bram, CHILD)).containsExactly(BREAD);
    }

    @Test
    void followsIntoAnotherConversationAndBack() {
        var second = talk("second", action(DialogueAction.Type.START_QUEST, WOLVES));
        var first = talk("first", action(DialogueAction.Type.OPEN_DIALOGUE, second.getId()));
        second.getNodes().get("hello").getActions().add(action(DialogueAction.Type.OPEN_DIALOGUE, first.getId()));
        assertThat(offers.offeredBy(npc("bram", first), ADULT)).containsExactly(WOLVES);
    }

    @Test
    void aMarkCountsOnlyWhereNoConversationKnowsBetter() {
        var mark = new NpcMark(1, 0xFFFF00, "!");
        mark.setQuest(WOLVES);
        var sign = npc("sign");
        sign.setMarks(List.of(mark));
        var bram = npc("bram", talk("work", action(DialogueAction.Type.START_QUEST, WOLVES), ADULTS));
        bram.setMarks(List.of(mark));
        assertThat(offers.offeredBy(sign, CHILD)).containsExactly(WOLVES);
        assertThat(offers.offeredBy(bram, CHILD)).isEmpty();
    }

    @Test
    void changedDefinitionsAreNoticed() {
        assertThat(offers.givers()).isEmpty();
        npc("bram", talk("work", action(DialogueAction.Type.START_QUEST, WOLVES)));
        assertThat(offers.givers()).hasSize(1);
    }
}
