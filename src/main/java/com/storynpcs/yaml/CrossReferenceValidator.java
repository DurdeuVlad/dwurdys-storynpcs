package com.storynpcs.yaml;

import com.storynpcs.domain.boss.BossAttack;
import com.storynpcs.domain.boss.BossPhase;
import com.storynpcs.domain.common.DiagnosticError;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.*;
import com.storynpcs.domain.job.JobType;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.worldevent.WorldEvent;
import com.storynpcs.domain.quest.QuestTargets;
import com.storynpcs.domain.role.smith.BlacksmithRole;
import com.storynpcs.domain.role.smith.UpgradeStep;
import com.storynpcs.domain.role.trainer.Lesson;
import com.storynpcs.domain.routine.Activity;
import com.storynpcs.domain.routine.RoutineStep;
import com.storynpcs.integration.OutsideKind;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Validates cross-references among all registered definitions:
 * - NPC dialogue and faction bindings.
 * - Dialogue internal node links, conditions, and actions.
 * - Quest prerequisites and cycle avoidance.
 * - Faction relationship matrix references.
 * - Transporter role destination references.
 */
public class CrossReferenceValidator {

    /**
     * Validates a proposed registry state for one save. Only problems the change introduces are
     * errors: an error that already exists in {@code before} (same code and message) is reported
     * as a warning, so one broken definition elsewhere in the world cannot block every other save
     * (#233). A save that fixes nothing still cannot make things worse.
     */
    public static ValidationResult validateChange(DefinitionRegistry before, DefinitionRegistry after) {
        ValidationResult proposed = validate(after);
        if (!proposed.hasErrors()) return proposed; // nothing to compare; an import saves thousands of times
        java.util.Set<String> existing = new HashSet<>();
        for (DiagnosticError e : validate(before).getErrors()) {
            existing.add(e.code() + "\u0000" + e.message());
        }
        ValidationResult result = ValidationResult.valid();
        for (DiagnosticError d : proposed.getDiagnostics()) {
            boolean preExisting = d.severity() == DiagnosticError.Severity.ERROR
                    && existing.contains(d.code() + "\u0000" + d.message());
            if (d.severity() == DiagnosticError.Severity.ERROR && !preExisting) {
                result.addError(d.file(), d.line(), d.column(), d.code(), d.message());
            } else if (preExisting) {
                result.addWarning(d.file(), d.line(), d.column(), d.code(),
                        "Already broken before this save (not blocking): " + d.message());
            } else if (d.severity() == DiagnosticError.Severity.WARNING) {
                result.addWarning(d.file(), d.line(), d.column(), d.code(), d.message());
            }
        }
        return result;
    }

    /** Shops, gifts and summoners that name something else; all of these do without it. */
    private static void validateServices(NpcDefinition npc, DefinitionRegistry registry, ValidationResult result) {
        NamespacedId shop = npc.getTrader() == null ? null : npc.getTrader().getSameShopAs();
        if (shop != null && registry.getNpc(shop).map(NpcDefinition::getTrader).isEmpty()) {
            result.addWarning("REF_NPC_SHOP_MISSING", String.format(
                    "NPC '%s' shares the shop of '%s', which has none, so nothing is for sale", npc.getId(), shop));
        }
        checkLessons(npc, registry, result);
        checkSmith(npc, registry, result);
        var job = npc.getJob();
        if (job == null) return;
        if (job.getType() == JobType.SPAWNER) {
            for (NamespacedId called : job.effectiveSpawns()) {
                if (registry.getNpc(called).isEmpty()) {
                    result.addWarning("REF_NPC_SPAWN_MISSING",
                            String.format("NPC '%s' calls unknown NPC '%s'", npc.getId(), called));
                }
            }
        }
        if (job.getType() == JobType.ITEM_GIVER) {
            for (DialogueCondition condition : job.getGiftConditions()) {
                com.storynpcs.domain.dialogue.DialogueGraphValidator.checkCondition(result,
                        "NPC '" + npc.getId() + "' gift condition", condition, "NPC_BAD_GIFT_CONDITION");
                if (!conditionTargetExists(condition, registry)) {
                    result.addWarning("REF_NPC_GIFT_CONDITION_MISSING", String.format(
                            "The gift of NPC '%s' depends on unknown %s '%s'", npc.getId(),
                            condition.getType(), condition.getTarget()));
                }
            }
        }
    }

    public static ValidationResult validate(DefinitionRegistry registry) {
        ValidationResult result = ValidationResult.valid();

        // 1. Validate NPC references
        for (NpcDefinition npc : registry.getAllNpcs()) {
            if (npc.getDialogueId() != null && registry.getDialogue(npc.getDialogueId()).isEmpty()) {
                result.addError("REF_NPC_DIALOGUE_MISSING",
                        String.format("NPC '%s' references unknown dialogue '%s'", npc.getId(), npc.getDialogueId()));
            }
            if (npc.getFactionId() != null && registry.getFaction(npc.getFactionId()).isEmpty()) {
                result.addError("REF_NPC_FACTION_MISSING",
                        String.format("NPC '%s' references unknown faction '%s'", npc.getId(), npc.getFactionId()));
            }
            for (NamespacedId dialogueId : npc.getMoreDialogues()) {
                if (dialogueId != null && registry.getDialogue(dialogueId).isEmpty()) {
                    result.addError("REF_NPC_DIALOGUE_MISSING",
                            String.format("NPC '%s' references unknown dialogue '%s'", npc.getId(), dialogueId));
                }
            }
            if (npc.getDisplay() != null) {
                npc.getDisplay().getAnimations().forEach((moment, animation) -> {
                    if (registry.findAnimation(animation) == null) {
                        result.addWarning("REF_NPC_ANIMATION_MISSING",
                                String.format("NPC '%s' has unknown animation '%s' for %s, so it moves as usual",
                                        npc.getId(), animation, moment.wire()));
                    }
                });
            }
            if (npc.getBoss() != null) checkBoss(npc, registry, result);
            if (npc.getRoutine() != null) checkRoutine(npc, registry, result);
            for (var mark : npc.getEffectiveMarks()) {
                if (mark.getQuest() != null && registry.getQuest(mark.getQuest()).isEmpty()) {
                    result.addWarning("REF_NPC_MARK_QUEST_MISSING",
                            String.format("NPC '%s' has a mark for unknown quest '%s', so the mark never shows",
                                    npc.getId(), mark.getQuest()));
                }
            }
            if (npc.getAvailability() != null) {
                for (DialogueCondition condition : npc.getAvailability().getConditions()) {
                    com.storynpcs.domain.dialogue.DialogueGraphValidator.checkCondition(result,
                            "NPC '" + npc.getId() + "' availability condition", condition,
                            "NPC_BAD_AVAILABILITY");
                    if (!conditionTargetExists(condition, registry)) {
                        result.addWarning("REF_NPC_AVAILABILITY_MISSING",
                                String.format("NPC '%s' availability names unknown %s '%s'", npc.getId(),
                                        condition.getType(), condition.getTarget()));
                    }
                }
            }
            validateServices(npc, registry, result);
            for (NamespacedId scriptId : npc.getScripts()) {
                if (scriptId != null && registry.getScript(scriptId).isEmpty()) {
                    result.addError("REF_NPC_SCRIPT_MISSING",
                            String.format("NPC '%s' binds unknown script '%s'", npc.getId(), scriptId));
                }
            }
        }

        // 2. Validate Dialogue graphs
        for (DialogueGraph graph : registry.getAllDialogues()) {
            if (graph.getNodes().isEmpty()) {
                result.addError("GRAPH_EMPTY", String.format("Dialogue '%s' has no nodes", graph.getId()));
                continue;
            }
            if (graph.getEntryNodeId() == null || !graph.getNodes().containsKey(graph.getEntryNodeId())) {
                result.addError("GRAPH_ENTRY_MISSING",
                        String.format("Dialogue '%s' entry node '%s' does not exist in graph",
                                graph.getId(), graph.getEntryNodeId()));
            }

            for (DialogueNode node : graph.getNodes().values()) {
                for (DialogueAction action : node.getActions()) {
                    validateAction(graph.getId(), action, registry, result);
                }
                if (node.getOptions() != null) {
                    for (DialogueEdge edge : node.getOptions()) {
                        if (edge.getText() == null || edge.getText().isBlank()) {
                            result.addError("GRAPH_EDGE_TEXT_MISSING",
                                    String.format("Dialogue '%s' node '%s' option has missing or empty text",
                                            graph.getId(), node.getId()));
                        }

                        String targetId = edge.getTargetNodeId();
                        if (targetId == null || !graph.getNodes().containsKey(targetId)) {
                            result.addError("GRAPH_DANGLING_EDGE",
                                    String.format("Dialogue '%s' node '%s' option points to non-existent node '%s'",
                                            graph.getId(), node.getId(), targetId));
                        }

                        if (edge.getCheck() != null) {
                            String failId = edge.getCheck().getFailNodeId();
                            if (failId == null || !graph.getNodes().containsKey(failId)) {
                                result.addError("GRAPH_DANGLING_EDGE",
                                        String.format("Dialogue '%s' node '%s' option points to non-existent node '%s' for a failed check",
                                                graph.getId(), node.getId(), failId));
                            }
                            if (edge.getCheck().getId() != null && registry.getCheck(edge.getCheck().getId()).isEmpty()) {
                                result.addWarning("GRAPH_CHECK_NOT_FOUND",
                                        String.format("Dialogue '%s' node '%s' asks for the unknown skill check '%s', which nobody has a bonus for",
                                                graph.getId(), node.getId(), edge.getCheck().getId()));
                            }
                        }

                        // Validate conditions
                        if (edge.getConditions() != null) {
                            for (DialogueCondition cond : edge.getConditions()) {
                                validateCondition("Dialogue '" + graph.getId() + "'", cond, registry, result);
                            }
                        }

                        // Validate actions
                        if (edge.getActions() != null) {
                            for (DialogueAction action : edge.getActions()) {
                                validateAction(graph.getId(), action, registry, result);
                            }
                        }
                    }
                }
            }
        }

        // 3. Validate Quest prerequisites, objectives, rewards, & circular dependencies
        for (Quest quest : registry.getAllQuests()) {
            if (quest.getPrerequisites() != null) {
                for (NamespacedId prereqId : quest.getPrerequisites()) {
                    if (registry.getQuest(prereqId).isEmpty()) {
                        result.addError("REF_QUEST_PREREQ_MISSING",
                                String.format("Quest '%s' prerequisite '%s' not found", quest.getId(), prereqId));
                    }
                }
                // Check cycle
                Set<NamespacedId> visited = new HashSet<>();
                if (hasCircularPrerequisite(quest.getId(), quest.getId(), registry, visited)) {
                    result.addError("CYCLE_QUEST_PREREQUISITE",
                            String.format("Quest '%s' has circular prerequisite dependency", quest.getId()));
                }
            }

            // Validate objectives (VULN-34)
            String owner = "Quest '" + quest.getId() + "'";
            if (quest.getObjectives() == null || quest.getObjectives().isEmpty()) {
                result.addError("QUEST_OBJ_EMPTY",
                        String.format("Quest '%s' has no objectives defined", quest.getId()));
            } else {
                for (var step : quest.getObjectives()) QuestPartChecks.step(owner, step, registry, result);
            }

            // Validate rewards (VULN-35)
            QuestPartChecks.rewards(owner, quest.getRewards(), registry, result);
            QuestPartChecks.timeLimit(owner, quest.getTimeLimitSeconds(), result);
        }

        for (var check : registry.getAllChecks()) {
            for (int i = 0; i < check.getBonuses().size(); i++) {
                var bonus = check.getBonuses().get(i);
                String where = "Skill check '" + check.getId() + "' bonus " + (i + 1);
                var asked = new java.util.ArrayList<>(bonus.getConditions());
                if (bonus.getFrom() != null) asked.add(new DialogueCondition(bonus.getFrom(), bonus.getTarget(), ">=", "1"));
                for (DialogueCondition condition : asked) {
                    if (!conditionTargetExists(condition, registry)) {
                        result.addWarning("REF_CHECK_BONUS_MISSING", where + " asks for unknown '" + condition.getTarget()
                                + "', so nobody gets it");
                    }
                }
            }
        }

        for (var board : registry.getAllBoards()) checkBoard(board, registry, result);
        for (var dungeon : registry.getAllDungeons()) {
            String owner = "Dungeon '" + dungeon.getId() + "'";
            QuestPartChecks.rewards(owner, dungeon.getRewards(), registry, result);
            QuestPartChecks.rewards(owner, dungeon.getRandomRewards(), registry, result);
            dungeon.getDifficulties().forEach(one -> QuestPartChecks.rewards(owner, one.getRewards(), registry, result));
        }
        for (WorldEvent event : registry.getAllEvents()) {
            String owner = "Event '" + event.getId() + "'";
            QuestPartChecks.rewards(owner, event.getRewards(), registry, result);
            QuestPartChecks.rewards(owner, event.getBestRewards(), registry, result);
            QuestPartChecks.rewards(owner, event.getLostRewards(), registry, result);
            if (event.getOccupation() != null) {
                QuestPartChecks.rewards(owner, event.getOccupation().getRewards(), registry, result);
            }
        }

        // 4. Validate faction relationship matrix references (issue #70)
        for (com.storynpcs.domain.faction.Faction faction : registry.getAllFactions()) {
            for (NamespacedId relatedId : faction.getRelationships().keySet()) {
                if (registry.getFaction(relatedId).isEmpty()) {
                    result.addError("REF_FACTION_RELATIONSHIP_MISSING",
                            String.format("Faction '%s' declares a relationship to unknown faction '%s'",
                                    faction.getId(), relatedId));
                }
            }
        }

        // 5. Validate transporter role destination references (issue #72)
        for (NpcDefinition npc : registry.getAllNpcs()) {
            if (npc.getTransporter() != null) {
                NamespacedId station = npc.getTransporter().getStationId();
                if (station != null && registry.getTransportLocation(station).isEmpty()) {
                    result.addError("REF_TRANSPORTER_STATION_MISSING",
                            String.format("NPC '%s' transporter role stands at unknown destination '%s'",
                                    npc.getId(), station));
                }
                for (NamespacedId destinationId : npc.getTransporter().getOfferedDestinationIds()) {
                    if (registry.getTransportLocation(destinationId).isEmpty()) {
                        result.addError("REF_TRANSPORTER_DESTINATION_MISSING",
                                String.format("NPC '%s' transporter role offers unknown destination '%s'",
                                        npc.getId(), destinationId));
                    }
                }
            }
        }

        return result;
    }

    private static void checkLessons(NpcDefinition npc, DefinitionRegistry registry, ValidationResult result) {
        if (npc.getTrainer() == null) return;
        Set<String> ids = new HashSet<>();
        for (Lesson lesson : npc.getTrainer().getLessons()) {
            String where = "NPC '" + npc.getId() + "' lesson '" + lesson.getId() + "'";
            if (lesson.getId().isBlank() || !ids.add(lesson.getId())) {
                result.addError("NPC_BAD_LESSON", where + " needs an id of its own");
            }
            DialogueGraphValidator.checkKind(result, where, "NPC_BAD_LESSON", lesson.getCustomType(),
                    OutsideKind.Use.REWARD);
            if (lesson.getTarget().isBlank()) result.addError("NPC_BAD_LESSON", where + " has no target");
            for (DialogueCondition condition : lesson.getConditions()) {
                DialogueGraphValidator.checkCondition(result, where + " condition", condition, "NPC_BAD_LESSON");
                if (!conditionTargetExists(condition, registry)) {
                    result.addWarning("REF_NPC_CONDITION_MISSING", where + " asks for unknown '"
                            + condition.getTarget() + "', so nobody gets it");
                }
            }
        }
    }

    private static void checkSmith(NpcDefinition npc, DefinitionRegistry registry, ValidationResult result) {
        BlacksmithRole smith = npc.getBlacksmith();
        if (smith == null) return;
        String who = "NPC '" + npc.getId() + "'";
        if (smith.getTakes() == BlacksmithRole.Takes.CHOSEN && smith.getItems().isEmpty()) {
            result.addWarning("NPC_IDLE_SMITH", who + " upgrades only chosen items, but none are chosen");
        }
        for (String item : smith.getItems()) {
            if (!QuestTargets.isThing(item)) {
                result.addError("NPC_BAD_SMITH", who + " upgrades '" + item
                        + "', which must be an item id or a tag such as #minecraft:swords");
            }
        }
        if (smith.stepTo(smith.getMaxLevel()).isEmpty()) {
            result.addWarning("NPC_IDLE_SMITH", who + " has no upgrade step up to level " + smith.getMaxLevel()
                    + ", so it can't upgrade anything");
        }
        Set<Integer> levels = new HashSet<>();
        for (UpgradeStep step : smith.getSteps()) {
            String where = who + " upgrade step from +" + step.getFrom();
            if (!levels.add(step.getFrom())) {
                result.addWarning("NPC_IDLE_SMITH", where + " is there twice, only the first one counts");
            }
            for (DialogueCondition condition : step.getConditions()) {
                DialogueGraphValidator.checkCondition(result, where + " condition", condition, "NPC_BAD_SMITH");
                if (!conditionTargetExists(condition, registry)) {
                    result.addWarning("REF_NPC_CONDITION_MISSING", where + " asks for unknown '"
                            + condition.getTarget() + "', so nobody gets it");
                }
            }
        }
    }

    /** False when the condition names a quest, faction or dialogue that does not exist. */
    private static boolean conditionTargetExists(DialogueCondition condition, DefinitionRegistry registry) {
        if (condition == null || condition.getType() == null || condition.getTarget() == null) return true;
        NamespacedId id;
        try {
            id = condition.getType() == DialogueCondition.Type.DUNGEON
                    ? com.storynpcs.domain.dungeon.DungeonAim.parse(condition.getTarget())
                            .map(com.storynpcs.domain.dungeon.DungeonAim::dungeon).orElse(null)
                    : NamespacedId.of(condition.getTarget());
            if (id == null) return true;
        } catch (IllegalArgumentException malformed) {
            return true; // reported by the field check
        }
        return switch (condition.getType()) {
            case QUEST_STATUS -> registry.getQuest(id).isPresent();
            case FACTION_STANDING, FACTION_POINTS -> registry.getFaction(id).isPresent();
            case DIALOGUE_SEEN -> registry.getDialogue(id).isPresent();
            case TITLE -> registry.getTitle(id).isPresent();
            case CHECK -> registry.getCheck(id).isPresent();
            case NPC_DEFEATS, BOSS_DROPS -> registry.getNpc(id).isPresent();
            case DUNGEON -> registry.getDungeon(id).isPresent();
            case SITE_LOOK -> registry.getSite(id).filter(site -> site.knows(condition.getValue().trim())).isPresent();
            default -> true;
        };
    }

    private static void validateCondition(String owner, DialogueCondition cond,
                                          DefinitionRegistry registry, ValidationResult result) {
        if (cond.getType() == DialogueCondition.Type.QUEST_STATUS) {
            try {
                NamespacedId qid = NamespacedId.of(cond.getTarget());
                if (registry.getQuest(qid).isEmpty()) {
                    result.addWarning("GRAPH_COND_QUEST_NOT_FOUND",
                            String.format("%s condition targets unknown quest '%s'", owner, qid));
                }
            } catch (Exception e) {
                result.addError("GRAPH_COND_INVALID_ID",
                        String.format("%s condition has invalid target quest id '%s'", owner, cond.getTarget()));
            }
        } else if (cond.getType() == DialogueCondition.Type.FACTION_STANDING) {
            try {
                NamespacedId fid = NamespacedId.of(cond.getTarget());
                if (registry.getFaction(fid).isEmpty()) {
                    result.addError("GRAPH_COND_FACTION_NOT_FOUND",
                            String.format("%s condition targets unknown faction '%s'", owner, fid));
                }
            } catch (Exception e) {
                result.addError("GRAPH_COND_INVALID_ID",
                        String.format("%s condition has invalid target faction id '%s'", owner, cond.getTarget()));
            }
        } else if (cond.getType() == DialogueCondition.Type.FACTION_POINTS) {
            try {
                NamespacedId fid = NamespacedId.of(cond.getTarget());
                if (registry.getFaction(fid).isEmpty()) {
                    result.addError("GRAPH_COND_FACTION_NOT_FOUND",
                            String.format("%s condition targets unknown faction '%s'", owner, fid));
                }
            } catch (Exception e) {
                result.addError("GRAPH_COND_INVALID_ID",
                        String.format("%s condition has invalid target faction id '%s'", owner, cond.getTarget()));
            }
            if (cond.getValue() == null || cond.getValue().isBlank()) {
                result.addError("GRAPH_COND_FACTION_POINTS_MISSING",
                        String.format("Dialogue '%s' FACTION_POINTS condition is missing value", owner));
            } else {
                try {
                    Integer.parseInt(cond.getValue().trim());
                } catch (NumberFormatException e) {
                    result.addError("GRAPH_COND_FACTION_POINTS_INVALID",
                            String.format("Dialogue '%s' FACTION_POINTS condition has non-integer value '%s'", owner, cond.getValue()));
                }
            }
        }
    }

    private static void validateAction(NamespacedId graphId, DialogueAction action,
                                       DefinitionRegistry registry, ValidationResult result) {
        if (action.getType() == DialogueAction.Type.START_QUEST ||
            action.getType() == DialogueAction.Type.ADVANCE_QUEST ||
            action.getType() == DialogueAction.Type.COMPLETE_QUEST) {
            try {
                NamespacedId qid = NamespacedId.of(action.getTarget());
                if (registry.getQuest(qid).isEmpty()) {
                    result.addError("GRAPH_ACTION_QUEST_NOT_FOUND",
                            String.format("Dialogue '%s' action targets unknown quest '%s'", graphId, qid));
                }
            } catch (Exception e) {
                result.addError("GRAPH_ACTION_INVALID_ID",
                        String.format("Dialogue '%s' action has invalid target quest id '%s'", graphId, action.getTarget()));
            }
        } else if (action.getType() == DialogueAction.Type.OPEN_DIALOGUE) {
            // A warning: two conversations can lead to each other, and one of them is always saved first.
            boolean known;
            try {
                known = registry.getDialogue(NamespacedId.of(action.getTarget())).isPresent();
            } catch (RuntimeException malformed) {
                known = false;
            }
            if (!known) {
                result.addWarning("GRAPH_ACTION_DIALOGUE_NOT_FOUND",
                        String.format("Dialogue '%s' has an option for unknown dialogue '%s', so it never shows",
                                graphId, action.getTarget()));
            }
        } else if (action.getType() == DialogueAction.Type.PLAY_ANIMATION) {
            NamespacedId animation;
            try {
                animation = NamespacedId.of(action.getTarget());
            } catch (RuntimeException malformed) {
                animation = null;
            }
            if (registry.findAnimation(animation) == null) {
                result.addWarning("GRAPH_ACTION_ANIMATION_NOT_FOUND",
                        String.format("Dialogue '%s' plays unknown animation '%s', so nothing moves",
                                graphId, action.getTarget()));
            }
        } else if (action.getType() == DialogueAction.Type.GIVE_TITLE) {
            if (NamespacedId.parse(action.getTarget()).flatMap(registry::getTitle).isEmpty()) {
                result.addWarning("GRAPH_ACTION_TITLE_NOT_FOUND",
                        String.format("Dialogue '%s' gives unknown title '%s'", graphId, action.getTarget()));
            }
        } else if (action.getType() == DialogueAction.Type.SHOW_LOOK) {
            String look = action.getValue() == null ? "" : action.getValue().trim();
            if (NamespacedId.parse(action.getTarget()).flatMap(registry::getSite)
                    .filter(site -> look.equals(com.storynpcs.domain.site.Look.AUTO) || site.knows(look)).isEmpty()) {
                result.addWarning("GRAPH_ACTION_LOOK_NOT_FOUND", String.format(
                        "Dialogue '%s' shows the unknown look '%s' of the site '%s'", graphId, look, action.getTarget()));
            }
        } else if (action.getType() == DialogueAction.Type.OPEN_BOARD) {
            if (NamespacedId.parse(action.getTarget()).flatMap(registry::getBoard).isEmpty()) {
                result.addWarning("GRAPH_ACTION_BOARD_NOT_FOUND",
                        String.format("Dialogue '%s' opens unknown board '%s'", graphId, action.getTarget()));
            }
        } else if (action.getType() == DialogueAction.Type.OPEN_DUNGEON) {
            if (!action.getTarget().trim().equals("random")
                    && NamespacedId.parse(action.getTarget()).flatMap(registry::getDungeon).isEmpty()) {
                result.addWarning("GRAPH_ACTION_DUNGEON_NOT_FOUND",
                        String.format("Dialogue '%s' opens unknown dungeon '%s'", graphId, action.getTarget()));
            }
        } else if (action.getType() == DialogueAction.Type.ADJUST_FACTION) {
            try {
                NamespacedId fid = NamespacedId.of(action.getTarget());
                if (registry.getFaction(fid).isEmpty()) {
                    result.addError("GRAPH_ACTION_FACTION_NOT_FOUND",
                            String.format("Dialogue '%s' action targets unknown faction '%s'", graphId, fid));
                }
            } catch (Exception e) {
                result.addError("GRAPH_ACTION_INVALID_ID",
                        String.format("Dialogue '%s' action has invalid target faction id '%s'", graphId, action.getTarget()));
            }
            if (action.getValue() == null || action.getValue().isBlank()) {
                result.addError("GRAPH_ACTION_FACTION_VALUE_MISSING",
                        String.format("Dialogue '%s' ADJUST_FACTION action is missing value", graphId));
            } else {
                try {
                    Integer.parseInt(action.getValue().trim());
                } catch (NumberFormatException e) {
                    result.addError("GRAPH_ACTION_FACTION_VALUE_INVALID",
                            String.format("Dialogue '%s' ADJUST_FACTION action has non-integer value '%s'", graphId, action.getValue()));
                }
            }
        }
    }

    /** Every target a task can get is checked like the target of a quest. */
    private static void checkBoard(com.storynpcs.domain.board.QuestBoard board, DefinitionRegistry registry,
                                   ValidationResult result) {
        String owner = "Board '" + board.getId() + "'";
        QuestPartChecks.rewards(owner + " chest", board.getChest(), registry, result);
        for (DialogueCondition condition : board.getConditions()) validateCondition(owner, condition, registry, result);
        for (var task : board.getTasks()) {
            String where = owner + " task '" + task.getKey() + "'";
            for (DialogueCondition condition : task.getConditions()) validateCondition(where, condition, registry, result);
            if (task.getQuest() != null) {
                if (com.storynpcs.domain.board.BoardRolls.isRoll(task.getQuest())
                        || registry.getQuest(task.getQuest()).isEmpty()) {
                    result.addError("BOARD_QUEST_MISSING", where + " is the quest '" + task.getQuest() + "', which does not exist");
                }
                continue;
            }
            for (String target : task.targets()) {
                var step = task.getStep().copy();
                step.setId(com.storynpcs.domain.board.BoardRolls.STEP);
                step.setTarget(target);
                QuestPartChecks.step(where, step, registry, result);
            }
            QuestPartChecks.rewards(where, task.getRewards(), registry, result);
            QuestPartChecks.timeLimit(where, task.getTimeLimitSeconds(), result);
        }
    }

    private static boolean hasCircularPrerequisite(NamespacedId rootId, NamespacedId currentId,
                                                  DefinitionRegistry registry, Set<NamespacedId> visited) {
        if (!visited.add(currentId)) {
            return currentId.equals(rootId);
        }
        var questOpt = registry.getQuest(currentId);
        if (questOpt.isEmpty() || questOpt.get().getPrerequisites() == null) {
            return false;
        }
        for (NamespacedId prereq : questOpt.get().getPrerequisites()) {
            if (prereq.equals(rootId)) return true;
            if (hasCircularPrerequisite(rootId, prereq, registry, visited)) {
                return true;
            }
        }
        return false;
    }

    /** Warnings only: the fight goes on without what is missing. */
    private static void checkRoutine(NpcDefinition npc, DefinitionRegistry registry, ValidationResult result) {
        for (RoutineStep step : npc.getRoutine().getSteps()) {
            String where = "NPC '" + npc.getId() + "' at " + step.getAt();
            if (step.getDialogueId() != null && registry.getDialogue(step.getDialogueId()).isEmpty()) {
                result.addError("REF_NPC_DIALOGUE_MISSING", where + " references unknown dialogue '" + step.getDialogueId() + "'");
            }
            if (step.getAnimation() != null && registry.findAnimation(step.getAnimation()) == null) {
                result.addWarning("REF_NPC_ANIMATION_MISSING", where + " has unknown animation '" + step.getAnimation()
                        + "', so it moves as usual");
            }
            boolean hasOwnPath = npc.getAi() != null && npc.getAi().getWaypointPath().size() > 0;
            if (step.getActivity() == Activity.PATROL && !hasOwnPath && (step.getPath() == null || step.getPath().size() == 0)) {
                result.addWarning("NPC_IDLE_ROUTINE", where + " walks from point to point, but there are no points, so it stands still");
            }
        }
    }

    private static void checkBoss(NpcDefinition npc, DefinitionRegistry registry, ValidationResult result) {
        List<BossAttack> attacks = new ArrayList<>(npc.getBoss().getAttacks());
        for (BossPhase phase : npc.getBoss().getPhases()) {
            attacks.addAll(phase.getAttacks());
            checkBossAnimation(npc, phase.getAnimation(), registry, result);
            checkBossHelper(npc, phase.getHelper(), registry, result);
        }
        for (BossAttack attack : attacks) {
            checkBossAnimation(npc, attack.getAnimation(), registry, result);
            checkBossHelper(npc, attack.getHelper(), registry, result);
        }
    }

    private static void checkBossAnimation(NpcDefinition npc, NamespacedId animation, DefinitionRegistry registry,
                                           ValidationResult result) {
        if (animation != null && registry.findAnimation(animation) == null) {
            result.addWarning("REF_NPC_ANIMATION_MISSING", String.format(
                    "NPC '%s' has unknown animation '%s' in its boss fight, so it moves as usual", npc.getId(), animation));
        }
    }

    /** Mobs of other mods are known only in the game, so this looks at NPCs alone. */
    private static void checkBossHelper(NpcDefinition npc, String helper, DefinitionRegistry registry,
                                        ValidationResult result) {
        if (helper == null || !helper.startsWith("storynpcs:")) return;
        if (NamespacedId.parse(helper).flatMap(registry::getNpc).isEmpty()) {
            result.addWarning("REF_NPC_HELPER_MISSING", String.format(
                    "NPC '%s' calls unknown NPC '%s' in its boss fight, so nobody comes", npc.getId(), helper));
        }
    }
}
