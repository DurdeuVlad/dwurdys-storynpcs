package com.storynpcs.runtime.quest;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dialogue.DialogueEdge;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dialogue.DialogueNode;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcMark;
import com.storynpcs.domain.routine.RoutineStep;
import com.storynpcs.yaml.DefinitionRegistry;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Who gives which quest: the NPCs whose conversation starts it, and those whose mark announces it.
 * Quests that only a script or a command starts have no giver.
 */
public final class QuestOffers {

    private static final Predicate<List<DialogueCondition>> ANYBODY = conditions -> true;

    private final Supplier<DefinitionRegistry> registry;
    private List<NamespacedId> givers = List.of();
    private long giversRevision = -1;

    public QuestOffers(Supplier<DefinitionRegistry> registry) {
        this.registry = registry;
    }

    /** The NPCs that give a quest to anybody at all. */
    public List<NamespacedId> givers() {
        DefinitionRegistry known = registry.get();
        if (giversRevision != known.revision()) {
            long revision = known.revision();
            givers = known.getAllNpcs().stream().filter(npc -> !offeredBy(npc, ANYBODY).isEmpty())
                    .map(NpcDefinition::getId).toList();
            giversRevision = revision;
        }
        return givers;
    }

    public void clear() {
        givers = List.of();
        giversRevision = -1;
    }

    /**
     * The quests somebody can get from this NPC by talking to it.
     *
     * @param meets whether that somebody meets all of these conditions
     */
    public Set<NamespacedId> offeredBy(NpcDefinition npc, Predicate<List<DialogueCondition>> meets) {
        Set<NamespacedId> said = new LinkedHashSet<>();
        for (DialogueGraph talk : openingTalks(npc, meets)) follow(talk, meets, said, new HashSet<>());
        // A mark is only a sign. It counts by itself when no conversation of the NPC starts the
        // quest at all, because then something else does, such as a script.
        Set<NamespacedId> startedByTalking = new HashSet<>();
        for (DialogueGraph talk : openingTalks(npc, ANYBODY)) {
            follow(talk, ANYBODY, startedByTalking, new HashSet<>());
        }
        for (NpcMark mark : npc.getEffectiveMarks()) {
            if (mark.getQuest() != null && mark.isAvailable() && !startedByTalking.contains(mark.getQuest())) {
                said.add(mark.getQuest());
            }
        }
        return said;
    }

    /** What the NPC may open with: for one player the first that is available, for anybody all of them. */
    private List<DialogueGraph> openingTalks(NpcDefinition npc, Predicate<List<DialogueCondition>> meets) {
        List<NamespacedId> ids = new ArrayList<>();
        ids.addAll(npc.getDialogues());
        if (npc.getRoutine() != null && npc.getRoutine().isUsed()) {
            npc.getRoutine().getSteps().stream().map(RoutineStep::getDialogueId)
                    .filter(id -> id != null && !ids.contains(id)).forEach(ids::add);
        }
        List<DialogueGraph> talks = new ArrayList<>();
        for (NamespacedId id : ids) {
            DialogueGraph talk = registry.get().getDialogue(id).orElse(null);
            if (talk == null || !meets.test(talk.getAvailability())) continue;
            talks.add(talk);
            if (meets != ANYBODY) break;
        }
        return talks;
    }

    private void follow(DialogueGraph talk, Predicate<List<DialogueCondition>> meets,
                        Set<NamespacedId> quests, Set<NamespacedId> followed) {
        if (!followed.add(talk.getId())) return;
        Set<String> heard = new HashSet<>();
        ArrayDeque<String> open = new ArrayDeque<>();
        if (talk.getEntryNodeId() != null) open.add(talk.getEntryNodeId());
        while (!open.isEmpty()) {
            String nodeId = open.poll();
            DialogueNode node = talk.getNode(nodeId).orElse(null);
            if (node == null || !heard.add(nodeId)) continue;
            act(node.getActions(), meets, quests, followed);
            if (node.getOptions() == null) continue;
            for (DialogueEdge answer : node.getOptions()) {
                if (!meets.test(answer.getConditions())) continue;
                act(answer.getActions(), meets, quests, followed);
                if (answer.getTargetNodeId() != null) open.add(answer.getTargetNodeId());
            }
        }
    }

    private void act(List<DialogueAction> actions, Predicate<List<DialogueCondition>> meets,
                     Set<NamespacedId> quests, Set<NamespacedId> followed) {
        if (actions == null) return;
        for (DialogueAction action : actions) {
            if (action.getType() != DialogueAction.Type.START_QUEST
                    && action.getType() != DialogueAction.Type.OPEN_DIALOGUE) continue;
            NamespacedId target;
            try {
                target = NamespacedId.of(action.getTarget());
            } catch (RuntimeException notAnId) {
                continue;
            }
            if (action.getType() == DialogueAction.Type.START_QUEST) {
                quests.add(target);
            } else {
                registry.get().getDialogue(target).filter(next -> meets.test(next.getAvailability()))
                        .ifPresent(next -> follow(next, meets, quests, followed));
            }
        }
    }
}
