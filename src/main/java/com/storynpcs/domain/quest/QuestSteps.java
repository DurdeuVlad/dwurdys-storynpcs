package com.storynpcs.domain.quest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Which objectives of a running quest a player can work on right now. */
public final class QuestSteps {

    private QuestSteps() {}

    /**
     * The open objectives in the order they were written. A conversation counts only once
     * everything listed before it is done, so it is a step only when it is the first open one,
     * and nothing after it is a step before it took place.
     */
    public static List<QuestObjective> next(List<QuestObjective> objectives, Predicate<QuestObjective> isDone) {
        List<QuestObjective> steps = new ArrayList<>();
        if (objectives == null) return steps;
        for (QuestObjective objective : objectives) {
            if (isDone.test(objective)) continue;
            if (objective.getType() == QuestObjective.Type.TALK_TO_NPC) {
                if (steps.isEmpty()) steps.add(objective);
                break;
            }
            steps.add(objective);
        }
        return steps;
    }
}
