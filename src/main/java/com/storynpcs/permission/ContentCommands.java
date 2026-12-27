package com.storynpcs.permission;

import com.storynpcs.creator.scene.SceneDefinition;
import com.storynpcs.creator.scene.SceneStep;
import com.storynpcs.domain.board.QuestBoard;
import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dungeon.Dungeon;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.worldevent.WorldEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The server commands inside quests, quest boards, conversations, scenes, dungeons and world events. The server runs them with rights of
 * its own, so somebody who may only write quests could make themselves an operator with one. New
 * commands therefore need {@link Right#ADMIN}; those that are already there may stay.
 */
public final class ContentCommands {

    private ContentCommands() {}

    public static boolean addsAny(@Nullable DialogueGraph before, DialogueGraph after) {
        return !(before == null ? Set.<String>of() : of(before)).containsAll(of(after));
    }

    public static boolean addsAny(@Nullable Quest before, Quest after) {
        return !(before == null ? Set.<String>of() : of(before)).containsAll(of(after));
    }

    public static boolean addsAny(@Nullable SceneDefinition before, SceneDefinition after) {
        return !(before == null ? Set.<String>of() : of(before)).containsAll(of(after));
    }

    public static boolean addsAny(@Nullable WorldEvent before, WorldEvent after) {
        return !(before == null ? Set.<String>of() : of(before)).containsAll(of(after));
    }

    public static boolean addsAny(@Nullable QuestBoard before, QuestBoard after) {
        return !(before == null ? Set.<String>of() : of(before)).containsAll(of(after));
    }

    public static boolean addsAny(@Nullable Dungeon before, Dungeon after) {
        return !(before == null ? Set.<String>of() : of(before)).containsAll(of(after));
    }

    private static Set<String> of(Dungeon dungeon) { return dungeon.getAllCommands().collect(Collectors.toSet()); }

    private static Set<String> of(QuestBoard board) {
        return Stream.concat(Stream.of(board.getChest()), board.getTasks().stream().map(task -> task.getRewards()))
                .flatMap(rewards -> commandsIn(rewards)).collect(Collectors.toSet());
    }

    private static Set<String> of(WorldEvent event) { return event.getAllCommands().collect(Collectors.toSet()); }

    private static Set<String> of(DialogueGraph dialogue) {
        if (dialogue.getNodes() == null) return Set.of();
        return dialogue.getNodes().values().stream().filter(Objects::nonNull)
                .flatMap(node -> Stream.concat(Stream.of(orNone(node.getActions())),
                        orNone(node.getOptions()).stream().filter(Objects::nonNull).map(edge -> orNone(edge.getActions()))))
                .flatMap(List::stream)
                .filter(action -> action != null && action.getType() == DialogueAction.Type.EXECUTE_COMMAND)
                .map(action -> String.valueOf(action.getTarget())).collect(Collectors.toSet());
    }

    private static Set<String> of(Quest quest) {
        return commandsIn(orNone(quest.getRewards())).collect(Collectors.toSet());
    }

    private static Stream<String> commandsIn(List<QuestReward> rewards) {
        return rewards.stream().filter(reward -> reward != null && reward.getType() == QuestReward.Type.COMMAND)
                .map(reward -> String.valueOf(reward.getTarget()));
    }

    private static Set<String> of(SceneDefinition scene) {
        return scene.getSteps().stream().filter(step -> step.action() == SceneStep.Action.COMMAND)
                .map(SceneStep::value).collect(Collectors.toSet());
    }

    private static <T> List<T> orNone(@Nullable List<T> list) { return list == null ? List.of() : list; }
}
