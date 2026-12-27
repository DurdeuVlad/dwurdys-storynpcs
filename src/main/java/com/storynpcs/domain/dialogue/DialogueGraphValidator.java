package com.storynpcs.domain.dialogue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;

import com.storynpcs.domain.check.DialogueCheck;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.integration.OutsideKind;
import com.storynpcs.integration.OutsideMod;
import com.storynpcs.domain.site.Look;
import com.storynpcs.domain.routine.GameClock;

/**
 * Static diagnostics for dialogue graphs: entry existence, node reachability,
 * dangling edge targets, and cycle detection. Cycles are diagnosed per node —
 * they are legal in directed-graph dialogue but must be intentional and visible
 * to authors rather than silent.
 */
public final class DialogueGraphValidator {

    public ValidationResult validate(DialogueGraph graph) {
        ValidationResult result = new ValidationResult();
        if (graph == null) {
            result.addError("DIALOGUE_GRAPH_NULL", "dialogue graph is null");
            return result;
        }
        if (graph.getNodes() == null || graph.getNodes().isEmpty()) {
            result.addError("DIALOGUE_EMPTY_GRAPH", "dialogue graph " + graph.getId() + " has no nodes");
            return result;
        }

        String entryId = graph.getEntryNodeId();
        if (entryId == null || entryId.isBlank()) {
            result.addError("DIALOGUE_MISSING_ENTRY", "dialogue graph " + graph.getId() + " has no entry node id");
        } else if (!graph.getNodes().containsKey(entryId)) {
            result.addError("DIALOGUE_MISSING_ENTRY",
                    "dialogue graph " + graph.getId() + " entry node '" + entryId + "' does not exist");
        }

        // Localization keys — optional; when present they must be valid
        // namespace:path identifiers (Minecraft translation-key charset).
        checkLocalizationKey(result, "titleKey", graph.getTitleKey());
        for (DialogueNode node : graph.getNodes().values()) {
            checkLocalizationKey(result, "node '" + node.getId() + "' textKey", node.getTextKey());
            if (node.getOptions() != null) {
                for (DialogueEdge edge : node.getOptions()) {
                    checkLocalizationKey(result,
                            "node '" + node.getId() + "' option textKey", edge.getTextKey());
                }
            }
        }

        // Graph-level availability conditions — the target's Dialog.availability.
        if (graph.getAvailability() != null) {
            for (DialogueCondition condition : graph.getAvailability()) {
                checkCondition(result, "graph '" + graph.getId() + "' availability",
                        condition, "DIALOGUE_BAD_AVAILABILITY_CONDITION");
            }
        }

        // Dangling edge targets + deep condition/action payload validation —
        // every edge must name a node that exists, and condition/action fields
        // must satisfy the semantics the runtime evaluator/executor implement.
        for (DialogueNode node : graph.getNodes().values()) {
            for (DialogueAction action : node.getActions()) {
                String where = "node '" + node.getId() + "' action";
                checkAction(result, where, action);
                if (action != null && action.getType() != null && !action.getType().worksOnLine()) {
                    result.addError("DIALOGUE_BAD_NODE_ACTION",
                            where + " " + action.getType() + " only works on an option");
                }
            }
            if (node.getOptions() == null) {
                continue;
            }
            for (DialogueEdge edge : node.getOptions()) {
                String target = edge.getTargetNodeId();
                String where = "node '" + node.getId() + "' option '" + edge.getText() + "'";
                if (target == null || target.isBlank()) {
                    result.addError("DIALOGUE_DANGLING_EDGE", where + " has no targetNodeId");
                } else if (!graph.getNodes().containsKey(target)) {
                    result.addError("DIALOGUE_DANGLING_EDGE", where + " leads to the missing node '" + target + "'");
                }
                if (edge.getCheck() != null) checkSkillCheck(result, where, edge, graph);
                if (edge.getConditions() != null) {
                    for (DialogueCondition condition : edge.getConditions()) {
                        checkCondition(result, where + " condition", condition,
                                "DIALOGUE_BAD_EDGE_CONDITION");
                    }
                }
                if (edge.getActions() != null) {
                    for (DialogueAction action : edge.getActions()) {
                        checkAction(result, where + " action", action);
                    }
                }
            }
        }

        // Reachability from entry — every authored node must be reachable.
        if (entryId != null && graph.getNodes().containsKey(entryId)) {
            Set<String> reachable = reachableFrom(graph, entryId);
            for (String nodeId : graph.getNodes().keySet()) {
                if (!reachable.contains(nodeId)) {
                    result.addError("DIALOGUE_UNREACHABLE_NODE",
                            "node '" + nodeId + "' is not reachable from entry '" + entryId + "'");
                }
            }
            // Cycle detection via DFS coloring — legal in directed graphs but
            // diagnosed so unintentional loops are visible to authors.
            for (String nodeId : nodesOnCycles(graph, entryId)) {
                result.addWarning("DIALOGUE_CYCLE",
                        "node '" + nodeId + "' participates in a cycle in graph " + graph.getId());
            }
        }
        return result;
    }

    /** Minecraft translation-key charset: namespace:path, lowercase. */
    private static final java.util.regex.Pattern LOCALIZATION_KEY =
            java.util.regex.Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    /** namespace:path identifier shape — quests, factions, items. */
    private static final java.util.regex.Pattern NAMESPACED_TARGET =
            java.util.regex.Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    /** Checks one condition's fields; also used for NPC availability. */
    public static void checkCondition(ValidationResult result, String where,
                                       DialogueCondition condition, String code) {
        if (condition == null || condition.getType() == null
                || condition.getTarget() == null || condition.getTarget().isBlank()) {
            result.addError(code, where + " without type/target");
            return;
        }
        String value = condition.getValue() != null ? condition.getValue().trim() : "";
        switch (condition.getType()) {
            case QUEST_STATUS -> {
                requireNamespacedTarget(result, where, code, condition.getTarget(), "quest");
                if (condition.getOperator() != null && !condition.getOperator().isBlank()
                        && !Set.of("==", "!=").contains(condition.getOperator().trim())) {
                    // Older versions ignored the operator here, so such files still load.
                    result.addWarning(code, where + " has unsupported operator '"
                            + condition.getOperator() + "', read as ==; use == or !=");
                }
                try {
                    com.storynpcs.domain.progression.QuestProgressState.Status
                            .valueOf(value.toUpperCase(java.util.Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    result.addError(code, where + " has unknown quest status '" + value + "'");
                }
            }
            case FACTION_STANDING -> {
                requireNamespacedTarget(result, where, code, condition.getTarget(), "faction");
                try {
                    com.storynpcs.domain.faction.FactionStanding
                            .valueOf(value.toUpperCase(java.util.Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    result.addError(code, where + " has unknown faction standing '" + value + "'");
                }
            }
            case FACTION_POINTS -> {
                requireNamespacedTarget(result, where, code, condition.getTarget(), "faction");
                if (!Set.of(">=", "<=", ">", "<", "==").contains(condition.getOperator())) {
                    result.addError(code, where + " has unsupported operator '"
                            + condition.getOperator() + "'");
                }
                if (!isInt(value)) {
                    result.addError(code, where + " has non-numeric points value '" + value + "'");
                }
            }
            case HAS_ITEM -> {
                requireNamespacedTarget(result, where, code, condition.getTarget(), "item");
                if (!value.isEmpty() && (!isInt(value) || Integer.parseInt(value) < 1)) {
                    result.addError(code, where + " has non-positive item count '" + value + "'");
                }
            }
            case HAS_PERMISSION -> {
                // target already non-blank; numeric op-level or dot-form node
            }
            case DIALOGUE_SEEN -> {
                requireNamespacedTarget(result, where, code, condition.getTarget(), "dialogue");
                if (!value.isEmpty() && !value.equalsIgnoreCase("true") && !value.equalsIgnoreCase("false")) {
                    result.addError(code, where + " has value '" + value + "', use true or false");
                }
            }
            case TIME_OF_DAY -> {
                String time = condition.getTarget().trim();
                if (!time.equalsIgnoreCase("DAY") && !time.equalsIgnoreCase("NIGHT") && GameClock.Span.parse(time).isEmpty()) {
                    result.addError(code, where + " has time '" + time + "', use DAY, NIGHT or times such as 18:00..22:00");
                }
            }
            case CUSTOM -> {
                OutsideKind kind = checkKind(result, where, code, condition.getCustomType(), OutsideKind.Use.CONDITION);
                if (kind == null) return;
                boolean number = kind.measure() == OutsideKind.Measure.NUMBER;
                Set<String> operators = number ? Set.of(">=", "<=", ">", "<", "==", "!=") : Set.of("==", "!=");
                if (!operators.contains(condition.getOperator() == null ? "" : condition.getOperator().trim())) {
                    result.addError(code, where + " has unsupported operator '" + condition.getOperator()
                            + "', use one of " + String.join(" ", new java.util.TreeSet<>(operators)));
                }
                if (number && !isInt(value)) {
                    result.addError(code, where + " has non-numeric value '" + value + "'");
                }
            }
            case REGION, REGION_FOUND, TITLE -> {
                requireNamespacedTarget(result, where, code, condition.getTarget(),
                        condition.getType() == DialogueCondition.Type.TITLE ? "title" : "region");
                requireSameOrNot(result, where, code, condition);
            }
            case SITE_LOOK -> {
                requireNamespacedTarget(result, where, code, condition.getTarget(), "site");
                requireSameOrNot(result, where, code, condition);
                if (!Look.WORLD.equals(value) && !Look.isKey(value)) {
                    result.addError(code, where + " has the value '" + value + "', use the key of a look, or world");
                }
            }
            case WORLD_EVENT -> {
                requireNamespacedTarget(result, where, code, condition.getTarget(), "event");
                requireSameOrNot(result, where, code, condition);
                if (!Set.of("RUNNING", "OCCUPIED", "WON", "LOST").contains(value.toUpperCase(java.util.Locale.ROOT))) {
                    result.addError(code, where + " has the value '" + value + "', use RUNNING, OCCUPIED, WON or LOST");
                }
            }
            case DATE -> {
                requireSameOrNot(result, where, code, condition);
                if (com.storynpcs.domain.worldevent.CalendarDays.parse(condition.getTarget()).isEmpty()) {
                    result.addError(code, where + " has no days of the year in 'target', such as 12-24 or 12-20..01-06");
                }
            }
            case PLAYER_LEVEL, LEVEL, SCOREBOARD, NPC_DEFEATS, BOSS_DROPS, GEAR_LEVEL, DUNGEON, CHECK -> {
                if (condition.getType() == DialogueCondition.Type.CHECK) {
                    requireNamespacedTarget(result, where, code, condition.getTarget(), "skill check");
                }
                if (condition.getType() == DialogueCondition.Type.DUNGEON
                        && com.storynpcs.domain.dungeon.DungeonAim.parse(condition.getTarget()).isEmpty()) {
                    result.addError(code, where + " has the target '" + condition.getTarget()
                            + "', use a dungeon id, one with #difficulty behind it, or *");
                }
                if (condition.getType() == DialogueCondition.Type.GEAR_LEVEL
                        && !com.storynpcs.domain.quest.QuestTargets.isThing(condition.getTarget())) {
                    result.addError(code, where + " target '" + condition.getTarget()
                            + "' must be an item id, a tag such as #minecraft:swords, or * for any item");
                }
                if (condition.getType() == DialogueCondition.Type.NPC_DEFEATS
                        || condition.getType() == DialogueCondition.Type.BOSS_DROPS) {
                    requireNamespacedTarget(result, where, code, condition.getTarget(), "NPC");
                }
                if (!Set.of(">=", "<=", ">", "<", "==").contains(condition.getOperator())) {
                    result.addError(code, where + " has unsupported operator '"
                            + condition.getOperator() + "'");
                }
                if (!isInt(value)) {
                    result.addError(code, where + " has non-numeric value '" + value + "'");
                }
            }
        }
    }

    /** What an answer gives away that a player could come back for again and again. */
    private static final Set<DialogueAction.Type> GIFTS = java.util.EnumSet.of(DialogueAction.Type.GIVE_ITEM,
            DialogueAction.Type.ADJUST_FACTION, DialogueAction.Type.CUSTOM);

    private static void checkSkillCheck(ValidationResult result, String where, DialogueEdge edge, DialogueGraph graph) {
        DialogueCheck check = edge.getCheck();
        String code = "DIALOGUE_BAD_CHECK";
        if (check.getId() == null) result.addError(code, where + " has a skill check without id");
        String fail = check.getFailNodeId();
        if (fail == null || fail.isBlank()) {
            result.addError(code, where + " has a skill check without failNodeId, the line that follows when it fails");
        } else if (!graph.getNodes().containsKey(fail)) {
            result.addError("DIALOGUE_DANGLING_EDGE", where + " leads to the missing node '" + fail + "' when its check fails");
        }
        if (check.getWaitMinutes() != null && check.getAfterFail() != DialogueCheck.AfterFail.WAIT) {
            result.addWarning(code, where + " has waitMinutes, which only count with afterFail WAIT");
        }
        if (check.getAfterPass() != DialogueCheck.AfterPass.HIDE && !edge.isOnceOnly() && edge.getConditions().isEmpty()
                && edge.getActions().stream().anyMatch(action -> action != null && GIFTS.contains(action.getType()))) {
            result.addWarning(code, where + " gives something each time that a player comes back after a passed check;"
                    + " afterPass HIDE gives it once");
        }
    }

    private static void requireSameOrNot(ValidationResult result, String where, String code, DialogueCondition condition) {
        if (!Set.of("==", "!=", "").contains(condition.getOperator() == null ? "" : condition.getOperator().trim())) {
            result.addError(code, where + " has unsupported operator '" + condition.getOperator() + "', use == or !=");
        }
    }

    private static void checkAction(ValidationResult result, String where, DialogueAction action) {
        if (action == null || action.getType() == null) {
            result.addError("DIALOGUE_BAD_EDGE_ACTION", where + " without type");
            return;
        }
        String target = action.getTarget() != null ? action.getTarget().trim() : "";
        String value = action.getValue() != null ? action.getValue().trim() : "";
        switch (action.getType()) {
            case START_QUEST, ADVANCE_QUEST, COMPLETE_QUEST ->
                    requireNamespacedTarget(result, where, "DIALOGUE_BAD_EDGE_ACTION",
                            target, "quest");
            case ADJUST_FACTION -> {
                requireNamespacedTarget(result, where, "DIALOGUE_BAD_EDGE_ACTION",
                        target, "faction");
                if (!isInt(value)) {
                    result.addError("DIALOGUE_BAD_EDGE_ACTION",
                            where + " has non-numeric faction delta '" + value + "'");
                }
            }
            case GIVE_ITEM -> {
                requireNamespacedTarget(result, where, "DIALOGUE_BAD_EDGE_ACTION",
                        target, "item");
                if (!value.isEmpty() && (!isInt(value) || Integer.parseInt(value) < 1)) {
                    result.addError("DIALOGUE_BAD_EDGE_ACTION",
                            where + " has non-positive item count '" + value + "'");
                }
            }
            case EXECUTE_COMMAND -> {
                if (target.isEmpty()) {
                    result.addError("DIALOGUE_BAD_EDGE_ACTION",
                            where + " EXECUTE_COMMAND without command target");
                }
            }
            case GIVE_TITLE -> requireNamespacedTarget(result, where, "DIALOGUE_BAD_EDGE_ACTION",
                    target, "title");
            case SHOW_LOOK -> {
                requireNamespacedTarget(result, where, "DIALOGUE_BAD_EDGE_ACTION", target, "site");
                if (!Look.WORLD.equals(value) && !Look.AUTO.equals(value) && !Look.isKey(value)) {
                    result.addError("DIALOGUE_BAD_EDGE_ACTION", where + " has the look '" + value
                            + "', use the key of a look, world or auto");
                }
            }
            case OPEN_BOARD -> requireNamespacedTarget(result, where, "DIALOGUE_BAD_EDGE_ACTION",
                    target, "board");
            case OPEN_DUNGEON -> {
                if (!target.trim().equals("random")) {
                    requireNamespacedTarget(result, where, "DIALOGUE_BAD_EDGE_ACTION", target, "dungeon");
                }
            }
            case PLAY_ANIMATION -> requireNamespacedTarget(result, where, "DIALOGUE_BAD_EDGE_ACTION",
                    target, "animation");
            case OPEN_ROLE -> {
                if (com.storynpcs.domain.role.NpcRoleKind.parse(target).isEmpty()) {
                    result.addError("DIALOGUE_BAD_EDGE_ACTION", where + " opens unknown service '" + target
                            + "' (use trader, banker, transporter, companion, item_giver, postman, trainer, blacksmith, auctioneer, or leave blank)");
                }
            }
            case OPEN_DIALOGUE -> requireNamespacedTarget(result, where, "DIALOGUE_BAD_EDGE_ACTION",
                    target, "dialogue");
            case CLOSE_DIALOGUE -> { /* no fields required */ }
            case CUSTOM -> {
                checkKind(result, where, "DIALOGUE_BAD_EDGE_ACTION", action.getCustomType(), OutsideKind.Use.REWARD);
                if (target.isEmpty()) result.addError("DIALOGUE_BAD_EDGE_ACTION", where + " without target");
                if (!value.isEmpty() && (!isInt(value) || Integer.parseInt(value) < 1)) {
                    result.addError("DIALOGUE_BAD_EDGE_ACTION", where + " has non-positive amount '" + value + "'");
                }
            }
        }
    }

    /**
     * Whether {@code customType} names something of another mod. That mod need not be installed; a kind that
     * nobody knows is only a warning, as it may come from a newer version.
     *
     * @return null when there is nothing more to check
     */
    public static OutsideKind checkKind(ValidationResult result, String where, String code, String customType,
                                        OutsideKind.Use use) {
        if (customType.isBlank()) {
            result.addError(code, where + " is CUSTOM without customType, such as "
                    + OutsideMod.allKinds().filter(kind -> kind.canBe(use)).findFirst().orElseThrow().id());
            return null;
        }
        OutsideKind kind = OutsideMod.kind(customType, use).orElse(null);
        if (kind == null) {
            result.addWarning(code, where + " has unknown customType '" + customType + "', so it does nothing. Known: "
                    + OutsideMod.allKinds().filter(known -> known.canBe(use)).map(OutsideKind::id)
                            .collect(java.util.stream.Collectors.joining(", ")));
        }
        return kind;
    }

    private static void requireNamespacedTarget(ValidationResult result, String where,
                                                String code, String target, String kind) {
        if (target == null || !NAMESPACED_TARGET.matcher(target.trim()).matches()) {
            result.addError(code,
                    where + " has malformed " + kind + " id '" + target + "'");
        }
    }

    private static boolean isInt(String s) {
        if (s == null || s.isEmpty()) return false;
        try {
            Integer.parseInt(s);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static void checkLocalizationKey(ValidationResult result, String field, String key) {
        if (key != null && !key.isBlank() && !LOCALIZATION_KEY.matcher(key).matches()) {
            result.addError("DIALOGUE_BAD_LOCALIZATION_KEY",
                    field + " '" + key + "' is not a valid namespace:path localization key");
        }
    }

    private static Set<String> reachableFrom(DialogueGraph graph, String start) {
        Set<String> visited = new HashSet<>();
        Queue<String> queue = new ArrayDeque<>();
        queue.add(start);
        while (!queue.isEmpty()) {
            String id = queue.poll();
            if (visited.add(id)) {
                DialogueNode node = graph.getNodes().get(id);
                if (node != null && node.getOptions() != null) {
                    for (DialogueEdge edge : node.getOptions()) {
                        edge.nextLines().stream().filter(graph.getNodes()::containsKey).forEach(queue::add);
                    }
                }
            }
        }
        return visited;
    }

    /** An option that closes the conversation or opens another one goes nowhere, whatever it names as its target. */
    private static boolean closes(DialogueEdge edge) {
        return edge.getActions() != null && edge.getActions().stream()
                .anyMatch(action -> action != null && (action.getType() == DialogueAction.Type.CLOSE_DIALOGUE
                        || action.getType() == DialogueAction.Type.OPEN_DIALOGUE));
    }

    /** Three-color DFS from entry; nodes that lie on a back-edge cycle are collected. */
    private static List<String> nodesOnCycles(DialogueGraph graph, String entryId) {
        Set<String> white = new HashSet<>(graph.getNodes().keySet());
        Set<String> grey = new HashSet<>();
        Set<String> cycleNodes = new HashSet<>();
        Deque<String> stack = new ArrayDeque<>();
        stack.push(entryId);
        while (!stack.isEmpty()) {
            String current = stack.peek();
            if (white.remove(current)) {
                grey.add(current);
            }
            boolean pushedChild = false;
            DialogueNode node = graph.getNodes().get(current);
            if (node != null && node.getOptions() != null) {
                for (DialogueEdge edge : node.getOptions()) {
                    for (String next : edge.nextLines()) {
                        if (!graph.getNodes().containsKey(next)
                                || closes(edge) && next.equals(edge.getTargetNodeId())) {
                            continue;
                        }
                        if (grey.contains(next)) {
                            cycleNodes.add(next);
                            cycleNodes.add(current);
                        } else if (white.contains(next)) {
                            stack.push(next);
                            pushedChild = true;
                        }
                    }
                }
            }
            if (!pushedChild) {
                stack.pop();
                grey.remove(current);
            }
        }
        return new ArrayList<>(cycleNodes);
    }
}
