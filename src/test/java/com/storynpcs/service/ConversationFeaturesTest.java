package com.storynpcs.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dialogue.DialogueEdge;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dialogue.DialogueGraphSerde;
import com.storynpcs.domain.dialogue.DialogueNode;
import com.storynpcs.domain.faction.Faction;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDefinitionSerde;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.editor.DialogueGraphLayout;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.yaml.CrossReferenceValidator;
import com.storynpcs.yaml.DefinitionRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/** Lines that do something by themselves, answers that go on with another conversation, and several per NPC. */
class ConversationFeaturesTest {

    private static final NamespacedId FIRST = NamespacedId.of("test:first");
    private static final NamespacedId SECOND = NamespacedId.of("test:second");
    private static final NamespacedId TOWN = NamespacedId.of("test:town");
    private static final NamespacedId ERRAND = NamespacedId.of("test:errand");

    @TempDir
    Path progress;
    private final UUID player = UUID.randomUUID();
    private DefinitionRegistry registry;
    private ProgressionRepository progression;
    private StoryNpcsApplicationService service;

    @BeforeEach
    void setUp() {
        registry = new DefinitionRegistry();
        progression = new ProgressionRepository(progress);
        service = new StoryNpcsApplicationService(registry, progression, new EventPublisher());
        registry.registerFaction(new Faction(TOWN, "Town", 1000, 500, 1500));
        Quest errand = new Quest(ERRAND, "Errand");
        errand.getObjectives().add(new QuestObjective("told", QuestObjective.Type.CUSTOM, "told", 2));
        registry.registerQuest(errand);

        DialogueGraph first = graph(FIRST, "a", line("a", "Hello",
                new DialogueAction(DialogueAction.Type.ADJUST_FACTION, "test:town", "10"),
                new DialogueAction(DialogueAction.Type.START_QUEST, "test:errand", ""),
                new DialogueAction(DialogueAction.Type.ADVANCE_QUEST, "test:errand", "told")));
        DialogueEdge on = new DialogueEdge("Go on", "a");
        on.getActions().add(new DialogueAction(DialogueAction.Type.OPEN_DIALOGUE, "test:second", ""));
        first.getNodes().get("a").addOption(on);
        first.getNodes().get("a").addOption(new DialogueEdge("Again", "a"));
        registry.registerDialogue(first);
        DialogueGraph second = graph(SECOND, "b", line("b", "Second"));
        second.getNodes().get("b").addOption(new DialogueEdge("Stay", "b"));
        registry.registerDialogue(second);
    }

    private static DialogueGraph graph(NamespacedId id, String entry, DialogueNode... lines) {
        DialogueGraph graph = new DialogueGraph(id, id.getPath(), entry);
        for (DialogueNode line : lines) graph.addNode(line);
        return graph;
    }

    private static DialogueNode line(String id, String text, DialogueAction... actions) {
        DialogueNode node = new DialogueNode(id, text);
        node.getActions().addAll(List.of(actions));
        return node;
    }

    private int points() {
        return progression.getOrCreate(player).getFactionScore(TOWN, 1000);
    }

    @Test
    @DisplayName("A line does its part each time it is said, and starts a quest only once")
    void lineActions() {
        service.startDialogue(player, FIRST);
        assertThat(points()).isEqualTo(1010);
        var quest = progression.getOrCreate(player).getQuestState(ERRAND);
        assertThat(quest.getStatus()).isEqualTo(QuestProgressState.Status.IN_PROGRESS);
        assertThat(quest.getObjectiveCounts()).containsEntry("told", 1);

        service.chooseDialogueOption(player, 1);
        assertThat(points()).isEqualTo(1020);
        assertThat(progression.getOrCreate(player).getQuestState(ERRAND).getObjectiveCounts()).containsEntry("told", 2);
    }

    @Test
    @DisplayName("An answer goes on with another conversation, which counts as had")
    void openDialogue() {
        service.startDialogue(player, FIRST);
        DialogueView view = service.chooseDialogueOption(player, 0);
        assertThat(view.nodeId()).isEqualTo("b");
        assertThat(view.text()).isEqualTo("Second");
        assertThat(service.getActiveSession(player).orElseThrow().getDialogueId()).isEqualTo(SECOND);
        assertThat(progression.getOrCreate(player).hasSeenDialogue(SECOND)).isTrue();
    }

    @Test
    @DisplayName("That answer is hidden while the other conversation is not available")
    void hiddenWhileUnavailable() {
        registry.getDialogue(SECOND).orElseThrow().setAvailability(List.of(new DialogueCondition(
                DialogueCondition.Type.FACTION_POINTS, "test:town", ">=", "1020")));
        assertThat(service.isDialogueAvailable(player, SECOND)).isFalse();
        assertThat(service.startDialogue(player, FIRST).options()).containsExactly("Again");
        assertThat(service.chooseDialogueOption(player, 0).options()).as("20 points now").containsExactly("Go on", "Again");
    }

    @Test
    @DisplayName("Only what works on a line is allowed there, and missing conversations are noticed")
    void validation() {
        registry.registerDialogue(graph(NamespacedId.of("test:bad"), "x",
                line("x", "Bad", new DialogueAction(DialogueAction.Type.CLOSE_DIALOGUE, "", ""))));
        NpcDefinition npc = new NpcDefinition(NamespacedId.of("test:mara"), "Mara");
        npc.setDialogueId(FIRST);
        npc.setMoreDialogues(List.of(SECOND, NamespacedId.of("test:gone")));
        registry.registerNpc(npc);
        ValidationResult result = CrossReferenceValidator.validate(registry);
        assertThat(result.formatReport()).contains("test:gone").doesNotContain("test:second");
        assertThat(service.saveDialogue(NamespacedId.of("test:bad"),
                registry.getDialogue(NamespacedId.of("test:bad")).orElseThrow()).hasErrors()).isTrue();
    }

    @Test
    @DisplayName("Saving keeps all of it, in files and in the editor")
    void roundTrip() {
        DialogueGraph first = registry.getDialogue(FIRST).orElseThrow();
        DialogueGraph loaded = DialogueGraphSerde.fromJson(DialogueGraphSerde.toJson(first)).orElseThrow();
        assertThat(loaded.getNodes().get("a").getActions()).extracting(DialogueAction::getType)
                .containsExactly(DialogueAction.Type.ADJUST_FACTION, DialogueAction.Type.START_QUEST,
                        DialogueAction.Type.ADVANCE_QUEST);
        assertThat(DialogueGraphSerde.toJson(
                DialogueGraphLayout.fromDialogueGraph(first).toDialogueGraph(FIRST, first.getTitle())))
                .isEqualTo(DialogueGraphSerde.toJson(first));

        NpcDefinition npc = new NpcDefinition(NamespacedId.of("test:mara"), "Mara");
        assertThat(NpcDefinitionSerde.toJson(npc)).doesNotContain("moreDialogues");
        npc.setDialogueId(FIRST);
        npc.setMoreDialogues(List.of(SECOND));
        assertThat(NpcDefinitionSerde.fromJson(NpcDefinitionSerde.toJson(npc)).orElseThrow().getDialogues())
                .containsExactly(FIRST, SECOND);
    }
}
