package com.storynpcs.service;

import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueEdge;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dialogue.DialogueNode;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.yaml.DefinitionRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DialogueOnceOnlyTest {

    @Test
    @DisplayName("Once-only answers that lead to the same line are used up one by one")
    void answersToTheSameLineAreSeparate(@TempDir Path dir) {
        NamespacedId id = NamespacedId.of("storynpcs", "rumours");
        DialogueNode start = new DialogueNode("start", "Ask away.");
        for (String text : List.of("About the mill?", "About the well?")) {
            DialogueEdge question = new DialogueEdge(text, "start");
            question.setOnceOnly(true);
            start.addOption(question);
        }
        DialogueGraph graph = new DialogueGraph(id, "Rumours", "start");
        graph.addNode(start);
        DefinitionRegistry registry = new DefinitionRegistry();
        registry.registerDialogue(graph);
        var service = new StoryNpcsApplicationService(registry, new ProgressionRepository(dir), new EventPublisher());
        UUID player = UUID.randomUUID();

        service.startDialogue(player, id);
        assertEquals(List.of("About the well?"), service.chooseDialogueOption(player, 0).options());
        assertEquals(List.of(), service.chooseDialogueOption(player, 0).options());
    }
}
