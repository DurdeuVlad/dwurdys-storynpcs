package com.storynpcs.permission;

import com.storynpcs.creator.scene.SceneDefinition;
import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.domain.dialogue.DialogueEdge;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dialogue.DialogueNode;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.editor.world.DefinitionForm;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Who may only write quests must not get operator rights through a command in one. */
class ContentCommandsTest {

    private static Quest quest(String... commands) {
        var quest = new Quest();
        quest.getRewards().add(new QuestReward(QuestReward.Type.EXPERIENCE, "xp", 5));
        for (String command : commands) quest.getRewards().add(new QuestReward(QuestReward.Type.COMMAND, command, 1));
        return quest;
    }

    @Test
    void aNewCommandCountsAndAnOldOneDoesNot() {
        assertThat(ContentCommands.addsAny(null, quest())).isFalse();
        assertThat(ContentCommands.addsAny(null, quest("op me"))).isTrue();
        assertThat(ContentCommands.addsAny(quest("say hi"), quest("say hi"))).isFalse();
        assertThat(ContentCommands.addsAny(quest("say hi"), quest())).isFalse();
        assertThat(ContentCommands.addsAny(quest("say hi"), quest("say hi", "op me"))).isTrue();
    }

    @Test
    void commandsOfLinesAndOfAnswersAreFound() {
        var command = new DialogueAction(DialogueAction.Type.EXECUTE_COMMAND, "op me", "");
        var onLine = new DialogueNode("start", "Hello");
        onLine.setActions(List.of(command));
        var onAnswer = new DialogueNode("start", "Hello");
        var answer = new DialogueEdge();
        answer.setActions(List.of(command));
        onAnswer.addOption(answer);
        for (var node : List.of(onLine, onAnswer)) {
            var dialogue = new DialogueGraph();
            dialogue.addNode(node);
            assertThat(ContentCommands.addsAny(null, dialogue)).isTrue();
            assertThat(ContentCommands.addsAny(dialogue, dialogue)).isFalse();
        }
    }

    @Test
    void commandsOfScenesAreFound() {
        var scene = DefinitionForm.read(SceneDefinition.class, """
                {"id": "storynpcs:play", "steps": [
                  {"atSeconds": 1, "npc": "storynpcs:guard", "do": "COMMAND", "value": "op me"}]}""").orElseThrow();
        assertThat(ContentCommands.addsAny(null, scene)).isTrue();
        assertThat(ContentCommands.addsAny(scene, scene)).isFalse();
    }

    @Test
    void theGuideListsEveryRight() throws Exception {
        String guide = Files.readString(Path.of("docs/CONFIGURATION.md"));
        for (Right right : Right.values()) assertThat(guide).contains("| `" + right.nodeName() + "` |");
    }
}
